package craftkit.sdk

import craftkit.api.ModuleContext
import craftkit.api.Registration
import craftkit.api.RuntimeMode
import craftkit.api.Scheduler
import craftkit.api.ServiceRef
import craftkit.api.Services
import craftkit.api.StateStore
import craftkit.api.command.CommandSpec
import craftkit.api.extension.Extension
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.kyori.adventure.text.Component
import org.bukkit.Server
import org.bukkit.event.Event
import org.bukkit.event.EventPriority
import org.bukkit.plugin.Plugin
import java.nio.file.Path
import java.util.Optional
import java.util.logging.Level
import java.util.logging.Logger
import kotlin.time.Duration

/**
 * Receiver of the [CraftModule] definition block. Wraps [ModuleContext] with Kotlin friendly helpers.
 */
@CraftDsl
class ModuleScope(
    val context: ModuleContext,
) {
    private val enableHooks = mutableListOf<ModuleScope.() -> Unit>()
    private val disableHooks = mutableListOf<ModuleScope.() -> Unit>()

    val id: String get() = context.id()
    val logger: Logger get() = context.logger()
    val server: Server get() = context.server()
    val plugin: Plugin get() = context.plugin()
    val mode: RuntimeMode get() = context.mode()
    val isDevelopment: Boolean get() = mode == RuntimeMode.DEVELOPMENT
    val dataFolder: Path get() = context.dataFolder()
    val state: StateStore get() = context.state()
    val services: Services get() = context.services()
    val scheduler: Scheduler get() = context.scheduler()

    /** Dispatcher for the server thread, bound to this module. */
    val mainDispatcher: MainThreadDispatcher by lazy { MainThreadDispatcher(scheduler) }

    /** Coroutine scope cancelled automatically when the module stops. */
    val coroutineScope: CoroutineScope by lazy {
        val handler =
            CoroutineExceptionHandler { _, error -> logger.log(Level.SEVERE, "Unhandled coroutine error", error) }
        CoroutineScope(SupervisorJob() + mainDispatcher + handler + CoroutineName("craftkit-$id")).also { scope ->
            context.resources().onClose { scope.cancel("Module $id stopped") }
        }
    }

    // ---------------------------------------------------------------- lifecycle

    /** Runs after the definition block finished registering everything. */
    fun onEnable(block: ModuleScope.() -> Unit) {
        enableHooks += block
    }

    /** Runs before resources are released (store reload-surviving data into [state] here). */
    fun onDisable(block: ModuleScope.() -> Unit) {
        disableHooks += block
    }

    internal fun fireEnable() = enableHooks.forEach { it(this) }

    internal fun fireDisable() =
        disableHooks.asReversed().forEach { hook ->
            try {
                hook(this)
            } catch (t: Throwable) {
                logger.log(Level.SEVERE, "onDisable hook failed", t)
            }
        }

    /** Registers [resource] to be closed with the module. */
    fun <T : AutoCloseable> T.closeWithModule(): T = context.resources().register(this)

    /** Runs [action] when the module stops. */
    fun onClose(action: () -> Unit): Registration = context.resources().onClose(action)

    // ------------------------------------------------------------------ events

    /** Listens to an event; the handler receives the event as `this`. */
    inline fun <reified E : Event> event(
        priority: EventPriority = EventPriority.NORMAL,
        ignoreCancelled: Boolean = false,
        noinline handler: E.() -> Unit,
    ): Registration = context.events().listen(E::class.java, priority, ignoreCancelled) { handler(it) }

    // ---------------------------------------------------------------- commands

    /** Registers a simple command. */
    fun command(
        name: String,
        vararg aliases: String,
        description: String = "",
        usage: String? = null,
        permission: String? = null,
        tabComplete: (CommandScope.() -> List<String>)? = null,
        handler: CommandScope.() -> Unit,
    ): Registration =
        context.commands().register(
            CommandSpec(
                name,
                aliases.toList(),
                description,
                usage,
                permission,
                { invocation -> CommandScope(invocation).handler() },
                tabComplete?.let { complete -> { invocation -> CommandScope(invocation).complete() } },
            ),
        )

    /** Registers a command with sub commands. */
    fun commandGroup(
        name: String,
        vararg aliases: String,
        description: String = "",
        permission: String? = null,
        block: CommandGroup.() -> Unit,
    ): Registration {
        val group = CommandGroup(name).apply(block)
        return context.commands().register(
            CommandSpec(
                name,
                aliases.toList(),
                description,
                "/$name <sub command>",
                permission,
                { invocation -> group.execute(CommandScope(invocation)) },
                { invocation -> group.complete(CommandScope(invocation)) },
            ),
        )
    }

    // ------------------------------------------------------------------- tasks

    /** Runs [block] every [period] on the server thread (or asynchronously). */
    fun repeatTask(
        period: Ticks,
        delay: Ticks = Ticks.ZERO,
        async: Boolean = false,
        block: () -> Unit,
    ): Registration {
        require(period.value > 0) { "period must be > 0 ticks" }
        return if (async) {
            scheduler.runAsyncTimer(delay.value, period.value, block)
        } else {
            scheduler.runTimer(delay.value, period.value, block)
        }
    }

    /** [repeatTask] with a [Duration] (`5.seconds`). */
    fun repeatTask(
        period: Duration,
        delay: Duration = Duration.ZERO,
        async: Boolean = false,
        block: () -> Unit,
    ): Registration = repeatTask(period.toTicks(), delay.toTicks(), async, block)

    /** Runs [block] once after [delay]. */
    fun delayedTask(
        delay: Ticks,
        block: () -> Unit,
    ): Registration = scheduler.runLater(delay.value, block)

    fun delayedTask(
        delay: Duration,
        block: () -> Unit,
    ): Registration = delayedTask(delay.toTicks(), block)

    /** Runs [block] off the server thread. */
    fun asyncTask(block: () -> Unit): Registration = scheduler.runAsync(block)

    /** Launches a coroutine on the server thread, cancelled when the module stops. */
    fun launch(block: suspend CoroutineScope.() -> Unit): Job = coroutineScope.launch(block = block)

    /** Switches to the server thread. */
    suspend fun <T> onMainThread(block: suspend CoroutineScope.() -> T): T = withContext(mainDispatcher, block)

    /** Switches to an I/O thread (database, HTTP, files). */
    suspend fun <T> offMainThread(block: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.IO, block)

    /** Suspends for [ticks] server ticks. */
    suspend fun waitTicks(ticks: Ticks) = delay(ticks.value * 50)

    // ---------------------------------------------------------------- services

    /** Provides [implementation] for contract [T]. */
    inline fun <reified T : Any> provide(implementation: T): Registration = services.provide(T::class.java, implementation)

    /** Re-resolving reference to contract [T]; safe to keep across reloads of the provider. */
    inline fun <reified T : Any> service(): ServiceRef<T> = services.ref(T::class.java)

    /** Observes provider changes of [T]. */
    inline fun <reified T : Any> watchService(noinline listener: (T?) -> Unit): Registration =
        services.watch(T::class.java) { opt: Optional<T> -> listener(opt.orElse(null)) }

    // -------------------------------------------------------------- extensions

    /** Returns an extension bundled with the module (e.g. `extension<Gui>()`). */
    inline fun <reified T : Extension> extension(): T = context.extension(T::class.java)

    // -------------------------------------------------------------------- misc

    /** Parses MiniMessage text. */
    fun text(miniMessage: String): Component = mm(miniMessage)

    /** Broadcasts a MiniMessage formatted text to every player and the console. */
    fun broadcast(miniMessage: String) {
        server.broadcast(mm(miniMessage))
    }
}
