package craftkit.runtime

import craftkit.api.Registration
import craftkit.api.ResourceScope
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Default [ResourceScope]: closes resources in reverse registration order and never throws on close.
 * Resources closed early (e.g. a listener unregistered by the module) are removed from the scope, so
 * long-running modules do not accumulate dead entries.
 */
class ResourceScopeImpl(
    val name: String,
    private val logger: Logger,
) : ResourceScope {
    private val lock = Any()
    private val entries = LinkedHashMap<Any, AutoCloseable>()

    @Volatile
    private var closed = false

    override fun <T : AutoCloseable> register(resource: T): T {
        val accepted =
            synchronized(lock) {
                if (!closed) {
                    entries[resource] = resource
                    true
                } else {
                    false
                }
            }
        if (!accepted) closeQuietly(resource)
        return resource
    }

    override fun onClose(action: Runnable): Registration {
        val token = Any()
        val registration = SimpleRegistration { synchronized(lock) { entries.remove(token) } }
        val accepted =
            synchronized(lock) {
                if (!closed) {
                    entries[token] = AutoCloseable { if (registration.isActive) action.run() }
                    true
                } else {
                    false
                }
            }
        if (!accepted) action.run()
        return registration
    }

    /**
     * Tracks a closeable and returns a [Registration] that also removes the entry when closed early.
     */
    fun track(closeAction: () -> Unit): Registration {
        lateinit var registration: Registration
        registration =
            SimpleRegistration {
                synchronized(lock) { entries.remove(registration) }
                closeAction()
            }
        register(registration)
        return registration
    }

    override fun child(name: String): ResourceScope = register(ResourceScopeImpl("${this.name}/$name", logger))

    override fun isClosed(): Boolean = closed

    /** Number of live entries (diagnostics / tests). */
    fun size(): Int = synchronized(lock) { entries.size }

    override fun close() {
        val toClose =
            synchronized(lock) {
                if (closed) return
                closed = true
                entries.values
                    .toList()
                    .asReversed()
                    .also { entries.clear() }
            }
        toClose.forEach(::closeQuietly)
    }

    private fun closeQuietly(resource: AutoCloseable) {
        try {
            resource.close()
        } catch (t: Throwable) {
            logger.log(Level.WARNING, "[$name] Failed to release $resource", t)
        }
    }
}
