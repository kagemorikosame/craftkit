package craftkit.runtime

import craftkit.api.Registration
import craftkit.api.Scheduler
import org.bukkit.plugin.Plugin
import org.bukkit.scheduler.BukkitTask
import java.util.concurrent.Callable
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.logging.Level
import java.util.logging.Logger

/**
 * Module scoped wrapper around the Bukkit scheduler. On close every task is cancelled and running
 * asynchronous tasks are awaited for [asyncGraceMillis].
 */
class SchedulerImpl(
    private val plugin: Plugin,
    private val scope: ResourceScopeImpl,
    private val logger: Logger,
    private val asyncGraceMillis: Long = 3_000,
) : Scheduler {
    private val tasks = ConcurrentHashMap.newKeySet<BukkitTask>()

    @Volatile
    private var closed = false

    init {
        scope.onClose { shutdown() }
    }

    private fun guard(task: Runnable): Runnable =
        Runnable {
            if (closed) return@Runnable
            try {
                task.run()
            } catch (t: Throwable) {
                logger.log(Level.SEVERE, "Error in scheduled task", t)
            }
        }

    private fun track(
        oneShot: Boolean,
        start: (Runnable) -> BukkitTask,
        task: Runnable,
    ): Registration {
        check(!closed) { "Module is stopping; cannot schedule new tasks" }
        lateinit var bukkitTask: BukkitTask
        val wrapped =
            if (oneShot) {
                Runnable {
                    try {
                        guard(task).run()
                    } finally {
                        tasks.remove(bukkitTask)
                    }
                }
            } else {
                guard(task)
            }
        bukkitTask = start(wrapped)
        tasks.add(bukkitTask)
        return SimpleRegistration {
            bukkitTask.cancel()
            tasks.remove(bukkitTask)
        }
    }

    private val bukkit get() = plugin.server.scheduler

    override fun run(task: Runnable): Registration = track(true, { bukkit.runTask(plugin, it) }, task)

    override fun runLater(
        delayTicks: Long,
        task: Runnable,
    ): Registration = track(true, { bukkit.runTaskLater(plugin, it, delayTicks) }, task)

    override fun runTimer(
        delayTicks: Long,
        periodTicks: Long,
        task: Runnable,
    ): Registration = track(false, { bukkit.runTaskTimer(plugin, it, delayTicks, periodTicks) }, task)

    override fun runAsync(task: Runnable): Registration = track(true, { bukkit.runTaskAsynchronously(plugin, it) }, task)

    override fun runAsyncTimer(
        delayTicks: Long,
        periodTicks: Long,
        task: Runnable,
    ): Registration = track(false, { bukkit.runTaskTimerAsynchronously(plugin, it, delayTicks, periodTicks) }, task)

    override fun <T> callSync(callable: Callable<T>): CompletableFuture<T> {
        if (isMainThread) {
            return try {
                CompletableFuture.completedFuture(callable.call())
            } catch (t: Throwable) {
                CompletableFuture.failedFuture(t)
            }
        }
        val future = CompletableFuture<T>()
        run {
            try {
                future.complete(callable.call())
            } catch (t: Throwable) {
                future.completeExceptionally(t)
            }
        }
        return future
    }

    private val mainExecutor =
        Executor { command ->
            if (closed || !plugin.isEnabled) throw RejectedExecutionException("Module stopped")
            bukkit.runTask(plugin, guard(command))
        }

    private val asyncExec =
        Executor { command ->
            if (closed || !plugin.isEnabled) throw RejectedExecutionException("Module stopped")
            bukkit.runTaskAsynchronously(plugin, guard(command))
        }

    override fun mainThreadExecutor(): Executor = mainExecutor

    override fun asyncExecutor(): Executor = asyncExec

    override fun isMainThread(): Boolean = plugin.server.isPrimaryThread

    /** Live task count (diagnostics / tests). */
    fun activeTasks(): Int = tasks.size

    private fun shutdown() {
        closed = true
        val snapshot = tasks.toList()
        tasks.clear()
        snapshot.forEach { runCatching { it.cancel() } }
        val deadline = System.currentTimeMillis() + asyncGraceMillis
        for (task in snapshot) {
            if (task.isSync) continue
            while (bukkit.isCurrentlyRunning(task.taskId) && System.currentTimeMillis() < deadline) {
                Thread.sleep(10)
            }
            if (bukkit.isCurrentlyRunning(task.taskId)) {
                logger.warning("Async task #${task.taskId} is still running after ${asyncGraceMillis}ms; it may reference the old module")
            }
        }
    }
}
