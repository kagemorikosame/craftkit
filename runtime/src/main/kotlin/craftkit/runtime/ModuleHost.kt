package craftkit.runtime

import craftkit.api.ModuleDescription
import craftkit.api.RuntimeMode
import org.bukkit.plugin.Plugin
import java.nio.file.Path

/** What differs between DevHost, standalone plugins and the test harness. */
interface ModuleHost {
    val plugin: Plugin
    val mode: RuntimeMode
    val services: ServiceBackend
    val commands: CommandBridge

    /** Data folder for a module. */
    fun dataFolder(description: ModuleDescription): Path

    /** Logger name shown in the console. */
    fun loggerName(description: ModuleDescription): String = "CraftKit/${description.id}"

    /** Prefix added to log lines, or null to log as-is. */
    fun logPrefix(description: ModuleDescription): String? = "[${description.id}]"

    /** Checks whether another module (by id) is currently enabled. */
    fun isModuleEnabled(id: String): Boolean = false
}
