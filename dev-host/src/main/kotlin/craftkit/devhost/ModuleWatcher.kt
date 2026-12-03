package craftkit.devhost

import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchService
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Watches the modules and control directories on a background thread and reports debounced change
 * batches. [onChange] receives the set of forced ids (from `control/<id>.reload`), or an empty set for
 * plain JAR changes, and is responsible for switching to the server thread.
 */
class ModuleWatcher(
    private val dirs: DevHostDirs,
    private val debounceMillis: Long,
    private val logger: Logger,
    private val onChange: (forced: Set<String>, all: Boolean) -> Unit,
) {
    private var service: WatchService? = null
    private var thread: Thread? = null

    fun start() {
        val watch = FileSystems.getDefault().newWatchService()
        dirs.modules.register(watch, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE)
        dirs.control.register(watch, ENTRY_CREATE, ENTRY_MODIFY)
        service = watch
        thread =
            Thread({ loop(watch) }, "CraftKit-ModuleWatcher").apply {
                isDaemon = true
                start()
            }
        // Pick up trigger files created while the server was offline.
        consumeControlFiles().takeIf { it.first.isNotEmpty() || it.second }?.let { onChange(it.first, it.second) }
    }

    fun stop() {
        runCatching { service?.close() }
        thread?.interrupt()
        thread = null
        service = null
    }

    private fun loop(watch: WatchService) {
        try {
            while (!Thread.currentThread().isInterrupted) {
                val key = watch.take()
                var relevant = key.pollEvents().any { event -> (event.context() as? Path)?.name?.let(::isRelevant) == true }
                key.reset()
                // Debounce: keep draining until the directory is quiet.
                while (true) {
                    val next = watch.poll(debounceMillis, java.util.concurrent.TimeUnit.MILLISECONDS) ?: break
                    relevant = relevant or next.pollEvents().any { event -> (event.context() as? Path)?.name?.let(::isRelevant) == true }
                    next.reset()
                }
                if (relevant) {
                    val (forced, all) = consumeControlFiles()
                    onChange(forced, all)
                }
            }
        } catch (_: InterruptedException) {
            // stopping
        } catch (_: ClosedWatchServiceException) {
            // stopping
        } catch (t: Throwable) {
            logger.log(Level.SEVERE, "Module watcher crashed; automatic reload disabled", t)
        }
    }

    private fun isRelevant(name: String) = name.endsWith(".jar") || name.endsWith(".reload")

    private fun consumeControlFiles(): Pair<Set<String>, Boolean> {
        val files = runCatching { dirs.control.listDirectoryEntries("*.reload") }.getOrDefault(emptyList())
        val ids = files.map { it.name.removeSuffix(".reload") }.toSet()
        files.forEach { runCatching { Files.deleteIfExists(it) } }
        return (ids - "all") to ("all" in ids)
    }
}
