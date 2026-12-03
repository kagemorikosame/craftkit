package craftkit.runtime

import craftkit.api.Registration
import craftkit.api.command.CommandFailure
import craftkit.api.command.CommandInvocation
import craftkit.api.command.CommandSpec
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.plugin.Plugin
import java.util.concurrent.ConcurrentHashMap
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Host level command registry.
 *
 * Every command name gets one stable [RouterCommand] registered in the server command map. Modules
 * only bind / unbind a handler to that router, so a hot reload swaps the implementation without
 * touching the Brigadier tree. New names (or changed aliases) trigger a command sync.
 */
class CommandBridge(
    private val plugin: Plugin,
    private val fallbackPrefix: String,
    /** Remove routers from the command map when unbound (standalone) instead of keeping them (DevHost). */
    private val removeWhenUnbound: Boolean,
) {
    private val routers = ConcurrentHashMap<String, RouterCommand>()

    @Volatile
    private var syncScheduled = false

    /** Binds [spec] for module [owner]. */
    fun bind(
        owner: String,
        spec: CommandSpec,
        logger: Logger,
    ): Registration {
        var router = routers[spec.name]
        val current = router?.binding
        check(current == null) {
            "Command /${spec.name} is already registered by module '${current?.owner}'"
        }
        if (router != null && router.aliases.toSet() != spec.aliases.toSet()) {
            unregisterRouter(router)
            router = null
        }
        if (router == null) {
            router = RouterCommand(spec.name, spec.aliases)
            val commandMap = plugin.server.commandMap
            if (!commandMap.register(spec.name, fallbackPrefix, router)) {
                logger.warning(
                    "/${spec.name} is already used by another plugin; use /$fallbackPrefix:${spec.name} instead",
                )
            }
            routers[spec.name] = router
            scheduleSync()
        }
        val binding = Binding(owner, spec, logger)
        router.bind(binding)
        val bound = router
        return SimpleRegistration {
            if (bound.unbind(binding) && removeWhenUnbound) {
                unregisterRouter(bound)
                scheduleSync()
            }
        }
    }

    /** Names of registered routers and their owners (diagnostics). */
    fun snapshot(): Map<String, String?> = routers.mapValues { it.value.binding?.owner }

    /** Removes every router from the command map (host shutdown). */
    fun shutdown() {
        routers.values.toList().forEach(::unregisterRouter)
    }

    private fun unregisterRouter(router: RouterCommand) {
        routers.remove(router.name, router)
        val commandMap = plugin.server.commandMap
        router.unregister(commandMap)
        try {
            commandMap.knownCommands.entries.removeIf { it.value === router }
        } catch (_: UnsupportedOperationException) {
            // Paper exposes an unmodifiable view; Command.unregister above already detached the router.
        }
    }

    private fun scheduleSync() {
        if (syncScheduled || !plugin.isEnabled) return
        syncScheduled = true
        try {
            plugin.server.scheduler.runTask(plugin, Runnable { syncNow() })
        } catch (_: Exception) {
            syncScheduled = false
        }
    }

    /** Pushes the command tree to the server and online players. */
    fun syncNow() {
        syncScheduled = false
        val server = plugin.server
        try {
            server.javaClass.getMethod("syncCommands").invoke(server)
        } catch (_: ReflectiveOperationException) {
            // Not a CraftServer (tests) - nothing to sync.
        } catch (_: RuntimeException) {
            // Best effort only.
        }
        server.onlinePlayers.forEach { player -> runCatching { player.updateCommands() } }
    }

    private class Binding(
        val owner: String,
        val spec: CommandSpec,
        val logger: Logger,
    )

    private class RouterCommand(
        name: String,
        aliases: List<String>,
    ) : Command(name, "", "/$name", aliases) {
        @Volatile
        var binding: Binding? = null
            private set

        fun bind(value: Binding) {
            binding = value
            description = value.spec.description
            usageMessage = value.spec.usage
            permission = value.spec.permission
        }

        fun unbind(value: Binding): Boolean {
            if (binding !== value) return false
            binding = null
            return true
        }

        override fun execute(
            sender: CommandSender,
            commandLabel: String,
            args: Array<out String>,
        ): Boolean {
            val current = binding
            if (current == null) {
                sender.sendMessage(Component.text("/$name is currently unavailable (module disabled or reloading).", NamedTextColor.RED))
                return true
            }
            val permission = current.spec.permission
            if (permission != null && !sender.hasPermission(permission)) {
                sender.sendMessage(Component.text("You do not have permission to use this command.", NamedTextColor.RED))
                return true
            }
            try {
                current.spec.handler.execute(CommandInvocation(sender, commandLabel, args.toList()))
            } catch (failure: CommandFailure) {
                sender.sendMessage(Component.text(failure.message ?: "Command failed", NamedTextColor.RED))
            } catch (t: Throwable) {
                current.logger.log(Level.SEVERE, "Error while executing /$commandLabel", t)
                sender.sendMessage(Component.text("An internal error occurred while running this command.", NamedTextColor.RED))
            }
            return true
        }

        override fun tabComplete(
            sender: CommandSender,
            alias: String,
            args: Array<out String>,
        ): List<String> {
            val current = binding ?: return emptyList()
            val completer = current.spec.completer ?: return emptyList()
            val permission = current.spec.permission
            if (permission != null && !sender.hasPermission(permission)) return emptyList()
            val typed = args.lastOrNull().orEmpty()
            return try {
                completer
                    .complete(CommandInvocation(sender, alias, args.toList()))
                    .filter { it.startsWith(typed, ignoreCase = true) }
            } catch (t: Throwable) {
                current.logger.log(Level.WARNING, "Error while tab completing /$alias", t)
                emptyList()
            }
        }
    }
}
