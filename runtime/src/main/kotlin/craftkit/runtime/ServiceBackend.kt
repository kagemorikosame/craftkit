package craftkit.runtime

import craftkit.api.Registration
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.server.ServiceRegisterEvent
import org.bukkit.event.server.ServiceUnregisterEvent
import org.bukkit.plugin.EventExecutor
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.ServicePriority
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.logging.Level

/** Storage behind [craftkit.api.Services]; differs between development and standalone mode. */
interface ServiceBackend {
    fun <T : Any> provide(
        owner: String,
        type: Class<T>,
        implementation: T,
    ): Registration

    fun <T : Any> find(type: Class<T>): T?

    fun <T : Any> watch(
        type: Class<T>,
        listener: (T?) -> Unit,
    ): Registration

    /** Owner and contract names of current providers (diagnostics). */
    fun snapshot(): Map<String, String> = emptyMap()
}

/**
 * In-memory registry shared by all modules of one DevHost. Keys are class *names*, and lookups
 * verify `isInstance`, so a stale contract class from an unloaded generation never leaks through.
 */
class LocalServiceBackend(
    private val plugin: Plugin,
) : ServiceBackend {
    private class Provider(
        val owner: String,
        val implementation: Any,
    )

    private val providers = ConcurrentHashMap<String, Provider>()
    private val listeners = ConcurrentHashMap<String, CopyOnWriteArrayList<() -> Unit>>()

    override fun <T : Any> provide(
        owner: String,
        type: Class<T>,
        implementation: T,
    ): Registration {
        require(type.isInstance(implementation)) { "${implementation.javaClass.name} does not implement ${type.name}" }
        val provider = Provider(owner, implementation)
        val previous = providers.put(type.name, provider)
        if (previous != null && previous.owner != owner) {
            plugin.logger.warning("Service ${type.name} of module '${previous.owner}' replaced by module '$owner'")
        }
        notify(type.name)
        return SimpleRegistration {
            if (providers.remove(type.name, provider)) notify(type.name)
        }
    }

    override fun <T : Any> find(type: Class<T>): T? {
        val implementation = providers[type.name]?.implementation ?: return null
        return if (type.isInstance(implementation)) type.cast(implementation) else null
    }

    override fun <T : Any> watch(
        type: Class<T>,
        listener: (T?) -> Unit,
    ): Registration {
        val callback = { listener(find(type)) }
        val list = listeners.computeIfAbsent(type.name) { CopyOnWriteArrayList() }
        list.add(callback)
        return SimpleRegistration { list.remove(callback) }
    }

    override fun snapshot(): Map<String, String> = providers.mapValues { it.value.owner }

    private fun notify(name: String) {
        listeners[name]?.forEach { callback ->
            try {
                callback()
            } catch (t: Throwable) {
                plugin.logger.log(Level.WARNING, "Service listener for $name failed", t)
            }
        }
    }
}

/** Standalone backend delegating to Bukkit's ServicesManager so other plugins can interoperate. */
class BukkitServiceBackend(
    private val plugin: Plugin,
) : ServiceBackend {
    override fun <T : Any> provide(
        owner: String,
        type: Class<T>,
        implementation: T,
    ): Registration {
        plugin.server.servicesManager.register(type, implementation, plugin, ServicePriority.Normal)
        return SimpleRegistration { plugin.server.servicesManager.unregister(type, implementation) }
    }

    override fun <T : Any> find(type: Class<T>): T? = plugin.server.servicesManager.load(type)

    override fun <T : Any> watch(
        type: Class<T>,
        listener: (T?) -> Unit,
    ): Registration {
        val bukkitListener = object : Listener {}
        val executor =
            EventExecutor { _, event ->
                val service =
                    when (event) {
                        is ServiceRegisterEvent -> event.provider.service
                        is ServiceUnregisterEvent -> event.provider.service
                        else -> null
                    }
                if (service == type) {
                    // Unregister events fire before removal completes; resolve on the next tick.
                    plugin.server.scheduler.runTask(plugin, Runnable { listener(find(type)) })
                }
            }
        val pm = plugin.server.pluginManager
        pm.registerEvent(ServiceRegisterEvent::class.java, bukkitListener, EventPriority.MONITOR, executor, plugin)
        pm.registerEvent(ServiceUnregisterEvent::class.java, bukkitListener, EventPriority.MONITOR, executor, plugin)
        return SimpleRegistration { HandlerList.unregisterAll(bukkitListener) }
    }

    override fun snapshot(): Map<String, String> =
        plugin.server.servicesManager
            .getKnownServices()
            .associate {
                it.name to (
                    plugin.server.servicesManager
                        .getRegistration(it)
                        ?.plugin
                        ?.name ?: "?"
                )
            }
}
