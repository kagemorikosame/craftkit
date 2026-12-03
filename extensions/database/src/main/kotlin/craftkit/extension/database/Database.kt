package craftkit.extension.database

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import craftkit.api.ModuleContext
import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import org.bukkit.configuration.ConfigurationSection
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * HikariCP connection pools owned by a module. Every pool is closed when the module stops or is hot
 * reloaded, so no connection or housekeeping thread outlives the module.
 *
 * ```kotlin
 * val db = extension<Database>()
 * val pool = db.connect(db.sqlite("data.db"))          // or DatabaseSettings("jdbc:mysql://...", "user", "pw")
 * launch {
 *     val coins = pool.query { conn ->
 *         conn.prepareStatement("SELECT coins FROM players WHERE uuid = ?").use { st ->
 *             st.setString(1, player.uniqueId.toString())
 *             st.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
 *         }
 *     }
 *     player.sendMessage("Coins: $coins")              // back on the server thread
 * }
 * ```
 *
 * JDBC drivers are not bundled: Paper ships the SQLite and MySQL drivers, other drivers must be shaded
 * into the module.
 */
class Database internal constructor(
    private val context: ExtensionContext,
) : Extension {
    private val module: ModuleContext get() = context.module()
    private val pools = CopyOnWriteArrayList<DatabasePool>()
    private val counter = AtomicInteger()

    /** Pools opened by this module that are still open. */
    val openPools: List<DatabasePool> get() = pools.filterNot { it.isClosed }

    /**
     * Opens a connection pool. Hikari's pool name is `craftkit-<moduleId>` (with a numeric suffix for
     * additional pools). The pool is closed automatically with the module; closing it earlier is allowed.
     */
    fun connect(settings: DatabaseSettings): DatabasePool {
        check(!context.resources().isClosed) { "The database extension of module ${module.id()} is closed" }
        val index = counter.getAndIncrement()
        val config =
            HikariConfig().apply {
                poolName = if (index == 0) "craftkit-${module.id()}" else "craftkit-${module.id()}-$index"
                jdbcUrl = settings.jdbcUrl
                settings.username?.let { username = it }
                settings.password?.let { password = it }
                settings.driverClassName?.let { driverClassName = it }
                maximumPoolSize = settings.maximumPoolSize
                minimumIdle = minOf(settings.maximumPoolSize, MIN_IDLE)
                settings.properties.forEach { (key, value) -> addDataSourceProperty(key, value) }
            }
        val dataSource = withModuleClassLoader { HikariDataSource(config) }
        val pool = DatabasePool(dataSource, module.scheduler(), module.logger())
        pools += pool
        context.resources().register(pool)
        return pool
    }

    /**
     * Settings for an SQLite database [file] in the module data folder (single connection, as SQLite
     * does not support concurrent writers).
     */
    fun sqlite(file: String = "database.db"): DatabaseSettings =
        DatabaseSettings(
            jdbcUrl = "jdbc:sqlite:${resolve(file)}",
            maximumPoolSize = 1,
            driverClassName = "org.sqlite.JDBC",
        )

    /** Settings for an embedded H2 database stored as [file] (without `.mv.db`) in the module data folder. */
    fun h2(file: String = "database"): DatabaseSettings =
        DatabaseSettings(
            jdbcUrl = "jdbc:h2:file:${resolve(file)}",
            driverClassName = "org.h2.Driver",
        )

    /**
     * Reads settings from a config section. Supports file databases relative to the data folder
     * (`type: sqlite` / `type: h2` with `file:`) and any JDBC URL (`url:`, see [DatabaseSettings.fromConfig]).
     */
    fun fromConfig(section: ConfigurationSection): DatabaseSettings =
        when (section.getString("type")?.lowercase()) {
            "sqlite" -> sqlite(section.getString("file") ?: "database.db")
            "h2" -> h2(section.getString("file") ?: "database")
            else -> DatabaseSettings.fromConfig(section)
        }

    override fun close() {
        pools.forEach { it.close() }
        pools.clear()
    }

    private fun resolve(file: String): String {
        val folder = module.dataFolder().toAbsolutePath()
        val target = folder.resolve(file).normalize()
        require(target.startsWith(folder)) { "Database file '$file' must be inside the module data folder" }
        Files.createDirectories(target.parent)
        return target.toString().replace('\\', '/')
    }

    /** Lets Hikari resolve drivers shaded into the module JAR. */
    private fun <T> withModuleClassLoader(block: () -> T): T {
        val thread = Thread.currentThread()
        val previous = thread.contextClassLoader
        thread.contextClassLoader = Database::class.java.classLoader
        try {
            return block()
        } finally {
            thread.contextClassLoader = previous
        }
    }

    private companion object {
        const val MIN_IDLE = 2
    }
}

/** Creates [Database] instances (registered through `META-INF/services`). */
class DatabaseFactory : ExtensionFactory<Database> {
    override fun type(): Class<Database> = Database::class.java

    override fun create(context: ExtensionContext): Database = Database(context)
}
