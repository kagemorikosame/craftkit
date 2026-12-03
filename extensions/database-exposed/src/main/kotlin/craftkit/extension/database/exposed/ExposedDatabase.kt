package craftkit.extension.database.exposed

import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import craftkit.extension.database.Database
import craftkit.extension.database.DatabasePool
import craftkit.extension.database.DatabaseSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.DatabaseConfig
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import java.util.concurrent.CopyOnWriteArrayList
import org.jetbrains.exposed.v1.jdbc.Database as JdbcDatabase

/**
 * [JetBrains Exposed](https://github.com/JetBrains/Exposed) on top of the CraftKit [Database] pools.
 *
 * ```kotlin
 * object Players : Table("players") {
 *     val uuid = varchar("uuid", 36)
 *     val coins = integer("coins").default(0)
 *     override val primaryKey = PrimaryKey(uuid)
 * }
 *
 * val exposed = extension<ExposedDatabase>()
 * val db = extension<Database>()
 * exposed.connect(db.sqlite("data.db"))
 * launch {
 *     exposed.transaction { SchemaUtils.create(Players) }
 *     val top = exposed.transaction { Players.selectAll().orderBy(Players.coins, SortOrder.DESC).limit(10).toList() }
 * }
 * ```
 *
 * Databases are unregistered from Exposed's `TransactionManager` and their pools closed when the module
 * stops, so a hot reloaded module never reuses a stale connection.
 */
class ExposedDatabase internal constructor(
    private val context: ExtensionContext,
    private val pools: Database,
) : Extension {
    private val connections = CopyOnWriteArrayList<ExposedConnection>()

    /** The first connection opened with [connect]; used by [transaction]. */
    val default: ExposedConnection
        get() = connections.firstOrNull() ?: error("No database connected: call ExposedDatabase.connect(...) first")

    /** Opens a pool with [settings] (see [Database.connect]) and connects Exposed to it. */
    fun connect(
        settings: DatabaseSettings,
        config: DatabaseConfig? = null,
    ): ExposedConnection = connect(pools.connect(settings), config)

    /** Connects Exposed to an existing [pool]. */
    fun connect(
        pool: DatabasePool,
        config: DatabaseConfig? = null,
    ): ExposedConnection {
        check(!context.resources().isClosed) { "The Exposed extension of module ${context.module().id()} is closed" }
        val database = JdbcDatabase.connect(pool.dataSource, databaseConfig = config)
        val connection = ExposedConnection(pool, database)
        connections += connection
        context.resources().register(connection)
        return connection
    }

    /** Runs [block] in a transaction of the [default] connection on [Dispatchers.IO]. */
    suspend fun <T> transaction(block: JdbcTransaction.() -> T): T = default.transaction(block)

    override fun close() {
        connections.forEach { it.close() }
        connections.clear()
    }
}

/**
 * An Exposed [database] connected to a CraftKit [pool].
 */
class ExposedConnection internal constructor(
    /** Underlying connection pool. */
    val pool: DatabasePool,
    /** Exposed database to pass to `transaction(db) { }` or use with [transaction]. */
    val database: JdbcDatabase,
) : AutoCloseable {
    @Volatile
    private var closed = false

    /** `true` once the module stopped (or [close] was called). */
    val isClosed: Boolean get() = closed || pool.isClosed

    /**
     * Runs [block] in an Exposed transaction on [Dispatchers.IO] and resumes on the caller's dispatcher
     * (the server thread when called from a module coroutine).
     */
    suspend fun <T> transaction(block: JdbcTransaction.() -> T): T = withContext(Dispatchers.IO) { transactionBlocking(block) }

    /** Runs [block] in an Exposed transaction on the calling thread (do not call on the server thread). */
    fun <T> transactionBlocking(block: JdbcTransaction.() -> T): T {
        check(!isClosed) { "Exposed connection ${pool.name} is closed" }
        return transaction(db = database, statement = block)
    }

    /** Unregisters the database from Exposed. The pool itself is closed by the database extension. */
    override fun close() {
        if (closed) return
        closed = true
        TransactionManager.closeAndUnregister(database)
    }

    override fun toString(): String = "ExposedConnection(${pool.name})"
}

/** Creates [ExposedDatabase] instances (registered through `META-INF/services`). */
class ExposedDatabaseFactory : ExtensionFactory<ExposedDatabase> {
    override fun type(): Class<ExposedDatabase> = ExposedDatabase::class.java

    override fun create(context: ExtensionContext): ExposedDatabase =
        ExposedDatabase(context, context.module().extension(Database::class.java))
}
