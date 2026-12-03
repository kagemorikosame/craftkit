package craftkit.standalone

import craftkit.api.ModuleDescription
import craftkit.api.RuntimeMode
import craftkit.runtime.BukkitServiceBackend
import craftkit.runtime.CommandBridge
import craftkit.runtime.DescriptorParser
import craftkit.runtime.ModuleHost
import craftkit.runtime.ModuleInstance
import craftkit.runtime.ServiceBackend
import craftkit.runtime.StateStoreImpl
import org.bukkit.event.EventPriority
import org.bukkit.event.HandlerList
import org.bukkit.event.Listener
import org.bukkit.event.server.ServerLoadEvent
import org.bukkit.plugin.EventExecutor
import org.bukkit.plugin.Plugin
import org.bukkit.plugin.java.JavaPlugin
import java.nio.file.Files
import java.nio.file.Path
import java.util.logging.Level

/**
 * `JavaPlugin` generated into every distributable JAR (`plugin.yml` `main`). It reads the bundled
 * `craftkit.yml` and runs the module with the bundled runtime - exactly the game logic that ran in
 * development, without DevHost or a compiler.
 */
open class CraftKitBootstrapPlugin : JavaPlugin() {
    private var instance: ModuleInstance? = null
    private var host: StandaloneHost? = null

    override fun onEnable() {
        val description =
            try {
                val text =
                    getResource(DescriptorParser.FILE_NAME)?.use { it.reader().readText() }
                        ?: error("${DescriptorParser.FILE_NAME} is missing from the plugin JAR")
                DescriptorParser.parse(text)
            } catch (e: Exception) {
                logger.log(Level.SEVERE, "Invalid CraftKit plugin JAR", e)
                server.pluginManager.disablePlugin(this)
                return
            }
        val host = StandaloneHost(this)
        this.host = host
        val module = ModuleInstance(description, javaClass.classLoader, host, StateStoreImpl())
        try {
            module.enable()
            instance = module
        } catch (e: Exception) {
            logger.log(Level.SEVERE, e.message, e.cause ?: e)
            reportSmokeTest(description, e.message ?: "enable failed")
            server.pluginManager.disablePlugin(this)
            return
        }
        reportSmokeTest(description, null)
    }

    override fun onDisable() {
        instance?.disable()
        instance = null
        host?.commands?.shutdown()
        host = null
    }

    /**
     * Support for `./gradlew craftSmokeTest`: when `-Dcraftkit.smokeTest=<dir>` is set, write the
     * result after the server finished loading and optionally shut the server down.
     */
    private fun reportSmokeTest(
        description: ModuleDescription,
        error: String?,
    ) {
        val dir = System.getProperty("craftkit.smokeTest") ?: return
        val write = {
            val target = Path.of(dir)
            Files.createDirectories(target)
            if (error == null) {
                Files.writeString(target.resolve("${description.id}.ok"), "enabled ${description.name} ${description.version}")
            } else {
                Files.writeString(target.resolve("${description.id}.failed"), error)
            }
        }
        if (error != null) {
            runCatching(write)
            return
        }
        val listener = object : Listener {}
        server.pluginManager.registerEvent(
            ServerLoadEvent::class.java,
            listener,
            EventPriority.MONITOR,
            EventExecutor { _, _ ->
                HandlerList.unregisterAll(listener)
                runCatching(write)
                if (System.getProperty("craftkit.smokeTest.shutdown").toBoolean()) {
                    server.scheduler.runTaskLater(this, Runnable { server.shutdown() }, 40)
                }
            },
            this,
        )
    }

    private class StandaloneHost(
        override val plugin: Plugin,
    ) : ModuleHost {
        override val mode = RuntimeMode.STANDALONE
        override val services: ServiceBackend = BukkitServiceBackend(plugin)
        override val commands = CommandBridge(plugin, plugin.name.lowercase(), removeWhenUnbound = true)

        override fun dataFolder(description: ModuleDescription): Path = plugin.dataFolder.toPath()

        override fun logPrefix(description: ModuleDescription): String? = null

        override fun loggerName(description: ModuleDescription): String = plugin.name

        override fun isModuleEnabled(id: String): Boolean =
            plugin.server.pluginManager.plugins.any {
                it.name.equals(id, true) &&
                    it.isEnabled
            }
    }
}
