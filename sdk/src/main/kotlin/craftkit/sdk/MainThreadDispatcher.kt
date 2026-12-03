package craftkit.sdk

import craftkit.api.Scheduler
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import java.util.concurrent.RejectedExecutionException
import kotlin.coroutines.CoroutineContext

/**
 * Dispatcher running coroutines on the Minecraft server thread, bound to a module lifetime.
 * When the module is stopped the coroutine is cancelled instead of touching the unloaded module.
 */
class MainThreadDispatcher(
    private val scheduler: Scheduler,
) : CoroutineDispatcher() {
    override fun isDispatchNeeded(context: CoroutineContext): Boolean = !scheduler.isMainThread

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        try {
            scheduler.mainThreadExecutor().execute(block)
        } catch (_: RejectedExecutionException) {
            context.cancel()
            Dispatchers.IO.dispatch(context, block)
        }
    }

    override fun toString(): String = "MinecraftMain"
}
