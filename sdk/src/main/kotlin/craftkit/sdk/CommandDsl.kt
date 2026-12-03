package craftkit.sdk

import craftkit.api.command.CommandFailure
import craftkit.api.command.CommandInvocation
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player

private val miniMessage = MiniMessage.miniMessage()

/** Parses a MiniMessage string (`"<green>Hello <bold>world"`). */
fun mm(text: String): Component = miniMessage.deserialize(text)

/** Sends a MiniMessage formatted message. */
fun CommandSender.sendRich(text: String) = sendMessage(mm(text))

/** Receiver of command handlers. */
@CraftDsl
class CommandScope(
    val invocation: CommandInvocation,
) {
    val sender: CommandSender get() = invocation.sender
    val label: String get() = invocation.label
    val args: List<String> get() = invocation.args

    /** True if the sender is a player. */
    val isPlayer: Boolean get() = sender is Player

    /** The sender as a player, failing with a message for console senders. */
    val player: Player get() = sender as? Player ?: fail("This command can only be used by players.")

    /** Argument at [index] or null. */
    fun arg(index: Int): String? = invocation.arg(index)

    /** Argument at [index] or a usage failure mentioning [name]. */
    fun requireArg(
        index: Int,
        name: String,
    ): String = arg(index) ?: fail("Missing argument <$name>.")

    fun intArg(
        index: Int,
        name: String,
    ): Int = requireArg(index, name).toIntOrNull() ?: fail("<$name> must be an integer.")

    fun doubleArg(
        index: Int,
        name: String,
    ): Double = requireArg(index, name).toDoubleOrNull()?.takeIf { it.isFinite() } ?: fail("<$name> must be a number.")

    fun playerArg(
        index: Int,
        name: String = "player",
    ): Player {
        val raw = requireArg(index, name)
        return Bukkit.getPlayerExact(raw) ?: fail("Player '$raw' is not online.")
    }

    /** Replies with a MiniMessage formatted text. */
    fun reply(text: String) = sender.sendMessage(mm(text))

    /** Replies with a component. */
    fun reply(component: Component) = sender.sendMessage(component)

    /** Aborts the command with a red error message. */
    fun fail(message: String): Nothing = throw CommandFailure(message)

    /** Fails unless the sender has [permission]. */
    fun requirePermission(permission: String) {
        if (!sender.hasPermission(permission)) fail("You do not have permission to do that.")
    }
}

/** Helper for common completions. */
object Completions {
    fun onlinePlayers(): List<String> = Bukkit.getOnlinePlayers().map { it.name }
}

/** A sub command of a [CommandGroup]. */
class SubCommand internal constructor(
    val name: String,
    val aliases: List<String>,
    val usage: String,
    val description: String,
    val permission: String?,
    val completer: (CommandScope.() -> List<String>)?,
    val handler: CommandScope.() -> Unit,
)

/** DSL for commands with sub commands: `/eco balance`, `/eco pay <player> <amount>`. */
@CraftDsl
class CommandGroup internal constructor(
    private val root: String,
) {
    private val subs = LinkedHashMap<String, SubCommand>()
    private var fallback: (CommandScope.() -> Unit)? = null

    fun sub(
        name: String,
        vararg aliases: String,
        usage: String = "",
        description: String = "",
        permission: String? = null,
        tabComplete: (CommandScope.() -> List<String>)? = null,
        handler: CommandScope.() -> Unit,
    ) {
        val sub = SubCommand(name.lowercase(), aliases.map { it.lowercase() }, usage, description, permission, tabComplete, handler)
        (listOf(sub.name) + sub.aliases).forEach { key ->
            require(key !in subs) { "Duplicate sub command '$key' in /$root" }
            subs[key] = sub
        }
    }

    /** Handler used when no / an unknown sub command is given. Defaults to a generated help. */
    fun default(handler: CommandScope.() -> Unit) {
        fallback = handler
    }

    internal fun execute(scope: CommandScope) {
        val first = scope.arg(0)?.lowercase()
        val sub = first?.let { subs[it] }
        if (sub == null) {
            val handler = fallback
            if (handler != null) handler(scope) else help(scope)
            return
        }
        sub.permission?.let(scope::requirePermission)
        sub.handler(CommandScope(scope.invocation.shift()))
    }

    internal fun complete(scope: CommandScope): List<String> {
        val visible = subs.values.distinct().filter { it.permission == null || scope.sender.hasPermission(it.permission) }
        if (scope.args.size <= 1) return visible.map { it.name }
        val sub = subs[scope.args[0].lowercase()] ?: return emptyList()
        if (sub.permission != null && !scope.sender.hasPermission(sub.permission)) return emptyList()
        return sub.completer?.invoke(CommandScope(scope.invocation.shift())) ?: emptyList()
    }

    private fun help(scope: CommandScope) {
        scope.reply("<gold>/$root</gold> <gray>sub commands:")
        subs.values
            .distinct()
            .filter { it.permission == null || scope.sender.hasPermission(it.permission) }
            .forEach { sub ->
                val desc = if (sub.description.isBlank()) "" else " <gray>- ${sub.description}"
                scope.reply(" <yellow>/$root ${sub.name}</yellow> ${sub.usage}$desc")
            }
    }

    private fun CommandInvocation.shift() = CommandInvocation(sender, "$label ${args.first()}", args.drop(1))
}
