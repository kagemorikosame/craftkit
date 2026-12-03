package craftkit.devhost

import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.command.TabExecutor
import java.time.Duration

/** `/craftkit` (alias `/ck`) management command. */
class DevHostCommand(
    private val plugin: CraftKitDevHostPlugin,
) : TabExecutor {
    private val mm = MiniMessage.miniMessage()

    private fun CommandSender.say(text: String) = sendMessage(mm.deserialize(text))

    override fun onCommand(
        sender: CommandSender,
        command: Command,
        label: String,
        args: Array<out String>,
    ): Boolean {
        val target = args.getOrNull(1)
        when (args.getOrNull(0)?.lowercase()) {
            null, "list", "status" -> {
                list(sender)
            }

            "reload" -> {
                withTarget(sender, target, "reload <id|all>") { reload(sender, it) }
            }

            "enable" -> {
                withTarget(sender, target, "enable <id>") {
                    plugin.manager.enable(it)
                    list(sender)
                }
            }

            "disable" -> {
                withTarget(sender, target, "disable <id>") {
                    plugin.manager.disable(it)
                    sender.say("<yellow>Disabled '$it' (and dependents). Use /craftkit enable $it to start it again.")
                }
            }

            "info" -> {
                withTarget(sender, target, "info <id>") { info(sender, it) }
            }

            "leaks" -> {
                leaks(sender)
            }

            "services" -> {
                val services =
                    plugin.manager.host.services
                        .snapshot()
                sender.say("<gold>Services (${services.size}):")
                services.forEach { (type, owner) -> sender.say(" <yellow>$type</yellow> <gray>by $owner") }
            }

            "commands" -> {
                val commands =
                    plugin.manager.host.commands
                        .snapshot()
                sender.say("<gold>Commands (${commands.size}):")
                commands.forEach { (name, owner) -> sender.say(" <yellow>/$name</yellow> <gray>${owner ?: "(unbound)"}") }
            }

            else -> {
                help(sender)
            }
        }
        return true
    }

    private inline fun withTarget(
        sender: CommandSender,
        target: String?,
        usage: String,
        action: (String) -> Unit,
    ) {
        if (target == null) sender.say("<red>Usage: /craftkit $usage") else action(target)
    }

    private fun reload(
        sender: CommandSender,
        target: String,
    ) {
        val manager = plugin.manager
        val available = manager.scan().keys
        if (target != "all" && target !in available) {
            sender.say("<red>No module JAR with id '$target' in ${plugin.dataFolder.name}/modules")
            return
        }
        val ids = if (target == "all") manager.loadedModules().map { it.id } + available else listOf(target)
        manager.reload(ids.distinct())
        list(sender)
    }

    private fun leaks(sender: CommandSender) {
        val alive = plugin.manager.leaks.check()
        if (alive.isEmpty()) {
            sender.say("<green>No leaked module class loaders. Old generations were garbage collected.")
            return
        }
        sender.say("<red>${alive.size} retired class loader(s) are still reachable:")
        alive.forEach { sender.say(" <gray>- ${it.moduleId} #${it.generation} (retired ${ago(it.retiredAt)} ago)") }
        sender.say("<gray>Something (static field, thread, external plugin) still references the old module.")
    }

    private fun list(sender: CommandSender) {
        val manager = plugin.manager
        val modules = manager.loadedModules()
        sender.say("<gold>CraftKit modules (${modules.size} running):")
        modules.forEach { m ->
            sender.say(
                " <green>●</green> <white>${m.id}</white> <gray>v${m.source.description.version} gen#${m.generation} - up ${ago(
                    m.loadedAt,
                )}",
            )
        }
        manager.failures().filterKeys { id -> modules.none { it.id == id } }.forEach { (id, reason) ->
            sender.say(" <red>●</red> <white>$id</white> <red>$reason")
        }
        manager
            .scan()
            .keys
            .filter { manager.isDisabledByUser(it) }
            .forEach { sender.say(" <gray>○ $it (disabled)") }
    }

    private fun info(
        sender: CommandSender,
        id: String,
    ) {
        val module = plugin.manager.loadedModules().firstOrNull { it.id == id }
        if (module == null) {
            sender.say("<red>Module '$id' is not running. ${plugin.manager.failures()[id] ?: ""}")
            return
        }
        val d = module.source.description
        val ctx = module.instance.context
        sender.say("<gold>${d.name}</gold> <gray>($id) v${d.version}")
        sender.say(" <gray>main:</gray> ${d.main}")
        sender.say(
            " <gray>generation:</gray> #${module.generation}  <gray>hot-reload:</gray> ${d.hotReload}" +
                "  <gray>preserve-state:</gray> ${d.preserveState}",
        )
        sender.say(" <gray>modules:</gray> ${d.allModuleDependencies().ifEmpty { listOf("-") }.joinToString()}")
        sender.say(" <gray>plugins:</gray> ${(d.requiredPlugins + d.optionalPlugins).ifEmpty { listOf("-") }.joinToString()}")
        sender.say(
            " <gray>scheduled tasks:</gray> ${ctx?.activeTasks() ?: 0}  <gray>state keys:</gray> ${module.instance.state.keys().size}",
        )
    }

    private fun help(sender: CommandSender) {
        sender.say("<gold>/craftkit</gold> <gray>commands:")
        listOf(
            "list" to "show modules",
            "reload <id|all>" to "reload a module and its dependents",
            "enable <id>" to "start a disabled module",
            "disable <id>" to "stop a module",
            "info <id>" to "module details",
            "leaks" to "check that old generations were garbage collected",
            "services" to "registered services",
            "commands" to "registered command routes",
        ).forEach { (cmd, desc) -> sender.say(" <yellow>/craftkit $cmd</yellow> <gray>- $desc") }
    }

    private fun ago(epochMillis: Long): String {
        val d = Duration.ofMillis(System.currentTimeMillis() - epochMillis)
        return when {
            d.toHours() > 0 -> "${d.toHours()}h${d.toMinutesPart()}m"
            d.toMinutes() > 0 -> "${d.toMinutes()}m${d.toSecondsPart()}s"
            else -> "${d.toSeconds()}s"
        }
    }

    override fun onTabComplete(
        sender: CommandSender,
        command: Command,
        alias: String,
        args: Array<out String>,
    ): List<String> {
        val subs = listOf("list", "reload", "enable", "disable", "info", "leaks", "services", "commands")
        return when (args.size) {
            1 -> {
                subs.filter { it.startsWith(args[0], true) }
            }

            2 -> {
                when (args[0].lowercase()) {
                    "reload" -> {
                        (plugin.manager.scan().keys + "all").filter { it.startsWith(args[1], true) }
                    }

                    "enable", "disable", "info" -> {
                        plugin.manager
                            .scan()
                            .keys
                            .filter { it.startsWith(args[1], true) }
                    }

                    else -> {
                        emptyList()
                    }
                }
            }

            else -> {
                emptyList()
            }
        }
    }
}
