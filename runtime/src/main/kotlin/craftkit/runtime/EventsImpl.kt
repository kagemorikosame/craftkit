package craftkit.runtime

import craftkit.api.Events
import craftkit.api.Registration
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.plugin.EventExecutor
import org.bukkit.plugin.Plugin
import java.util.function.Consumer
import java.util.logging.Level
import java.util.logging.Logger

/** Registers one dedicated [Listener] per subscription so it can be removed individually. */
class EventsImpl(
    private val plugin: Plugin,
    private val scope: ResourceScopeImpl,
    private val logger: Logger,
) : Events {
    override fun <E : Event> listen(
        type: Class<E>,
        priority: EventPriority,
        ignoreCancelled: Boolean,
        handler: Consumer<in E>,
    ): Registration {
        val listener = object : Listener {}
        val executor =
            EventExecutor { _, event ->
                if (type.isInstance(event)) {
                    try {
                        handler.accept(type.cast(event))
                    } catch (t: Throwable) {
                        logger.log(Level.SEVERE, "Error while handling ${type.simpleName}", t)
                    }
                }
            }
        plugin.server.pluginManager.registerEvent(type, listener, priority, executor, plugin, ignoreCancelled)
        return scope.track { HandlerList.unregisterAll(listener) }
    }
}
