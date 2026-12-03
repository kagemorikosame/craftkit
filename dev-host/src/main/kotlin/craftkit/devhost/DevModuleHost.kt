package craftkit.devhost

import craftkit.api.ModuleDescription
import craftkit.api.RuntimeMode
import craftkit.runtime.CommandBridge
import craftkit.runtime.LocalServiceBackend
import craftkit.runtime.ModuleHost
import org.bukkit.plugin.Plugin
import java.nio.file.Path

/** [ModuleHost] for development: shared service registry and stable command entry points. */
class DevModuleHost(
    override val plugin: Plugin,
    private val dataRoot: Path,
    private val enabledCheck: (String) -> Boolean,
) : ModuleHost {
    override val mode = RuntimeMode.DEVELOPMENT
    override val services = LocalServiceBackend(plugin)
    override val commands = CommandBridge(plugin, "craftkit", removeWhenUnbound = false)

    override fun dataFolder(description: ModuleDescription): Path = dataRoot.resolve(description.id)

    // The logger name (CraftKit/<id>) already identifies the module in the console.
    override fun logPrefix(description: ModuleDescription): String? = null

    override fun isModuleEnabled(id: String): Boolean = enabledCheck(id)
}
