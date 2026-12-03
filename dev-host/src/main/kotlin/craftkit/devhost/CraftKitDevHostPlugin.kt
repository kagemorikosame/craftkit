package craftkit.devhost

import org.bukkit.plugin.java.JavaPlugin

/**
 * CraftKit-DevHost entry point. Put this JAR into `plugins/`, deploy module JARs to
 * `plugins/CraftKit/modules/` (done by `./gradlew craftDev`), and they are loaded and hot reloaded.
 */
open class CraftKitDevHostPlugin : JavaPlugin() {
    lateinit var manager: ModuleManager
        private set
    private var watcher: ModuleWatcher? = null

    override fun onEnable() {
        saveDefaultConfig()
        val dirs = DevHostDirs(dataFolder.toPath())
        dirs.create()
        manager = ModuleManager(this, dirs, config.getBoolean("persist-state", true))
        getCommand("craftkit")?.let { command ->
            val executor = DevHostCommand(this)
            command.setExecutor(executor)
            command.tabCompleter = executor
        }
        // Load modules after every other plugin is enabled (first server tick).
        server.scheduler.runTask(
            this,
            Runnable {
                manager.loadAll()
                logSummary()
                if (config.getBoolean("watch", true)) startWatcher(dirs)
            },
        )
        logger.info("CraftKit DevHost ready - modules directory: ${dirs.modules}")
    }

    private fun startWatcher(dirs: DevHostDirs) {
        val watcher =
            ModuleWatcher(dirs, config.getLong("debounce-millis", 400), logger) { forced, all ->
                if (!isEnabled) return@ModuleWatcher
                server.scheduler.runTask(
                    this,
                    Runnable {
                        if (all) {
                            manager.reload(manager.loadedModules().map { it.id } + forced)
                        } else {
                            manager.sync(forced)
                        }
                    },
                )
            }
        watcher.start()
        this.watcher = watcher
    }

    private fun logSummary() {
        val modules = manager.loadedModules()
        logger.info("${modules.size} module(s) enabled: ${modules.joinToString { it.id }.ifEmpty { "-" }}")
        manager.failures().forEach { (id, reason) -> logger.warning("Module '$id' is not running: $reason") }
    }

    override fun onDisable() {
        watcher?.stop()
        watcher = null
        if (::manager.isInitialized) manager.disableAll()
    }
}
