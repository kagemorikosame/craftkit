package craftkit.extension.database

import com.zaxxer.hikari.HikariDataSource
import craftkit.api.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.sql.Connection
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Logger
import javax.sql.DataSource

/**
 * A HikariCP pool opened with [Database.connect]. Closed automatically when the module stops.
 */
class DatabasePool internal constructor(
    private val hikari: HikariDataSource,
    private val scheduler: Scheduler,
    private val logger: Logger,
) : AutoCloseable {
    private val warnedMainThread = AtomicBoolean()

    /** The pooled [DataSource] (for libraries such as Exposed, jOOQ or Flyway). */
    val dataSource: DataSource get() = hikari

    /** Hikari pool name (`craftkit-<moduleId>`). */
    val name: String get() = hikari.poolName

    /** `true` once the pool has been closed. */
    val isClosed: Boolean get() = hikari.isClosed

    /**
     * Borrows a connection, runs [block] and returns the connection to the pool. This blocks the calling
     * thread: prefer [query] from coroutines. A warning is logged (once per pool) when called on the
     * server thread.
     */
    fun <T> withConnection(block: (Connection) -> T): T {
        check(!isClosed) { "Database pool $name is closed" }
        if (scheduler.isMainThread && warnedMainThread.compareAndSet(false, true)) {
            logger.warning(
                "Database pool $name is used on the server thread; this blocks the server. Use query { } " +
                    "from a coroutine or run it asynchronously.",
            )
        }
        return hikari.connection.use(block)
    }

    /** Runs [block] with a pooled connection on [Dispatchers.IO] and resumes on the caller's dispatcher. */
    suspend fun <T> query(block: (Connection) -> T): T = withContext(Dispatchers.IO) { withConnection(block) }

    /**
     * Runs [block] in a transaction on [Dispatchers.IO]: commits when it returns, rolls back when it throws.
     */
    suspend fun <T> transaction(block: (Connection) -> T): T =
        query { connection ->
            val previous = connection.autoCommit
            connection.autoCommit = false
            try {
                block(connection).also { connection.commit() }
            } catch (t: Throwable) {
                connection.rollback()
                throw t
            } finally {
                connection.autoCommit = previous
            }
        }

    /** Closes the pool and all its connections. */
    override fun close() {
        if (!hikari.isClosed) hikari.close()
    }

    override fun toString(): String = "DatabasePool($name)"
}
