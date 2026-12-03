package craftkit.sdk

import craftkit.api.Module
import craftkit.api.ModuleContext

/**
 * Base class for Kotlin modules written with the CraftKit DSL.
 *
 * ```kotlin
 * class ExampleModule : CraftModule({
 *     onEnable { logger.info("Loaded!") }
 *     event<PlayerJoinEvent> { player.sendMessage("Welcome!") }
 *     command("hello") { reply("Hello!") }
 *     repeatTask(period = 20.ticks) { /* every second */ }
 * })
 * ```
 *
 * The definition block runs every time the module is enabled (including after a hot reload), and
 * everything it registers is released automatically when the module is disabled.
 */
abstract class CraftModule(
    private val definition: ModuleScope.() -> Unit,
) : Module {
    private var scope: ModuleScope? = null

    final override fun enable(context: ModuleContext) {
        val moduleScope = ModuleScope(context)
        scope = moduleScope
        moduleScope.definition()
        moduleScope.fireEnable()
    }

    final override fun disable(context: ModuleContext) {
        val moduleScope = scope ?: return
        scope = null
        moduleScope.fireDisable()
    }
}

/** Marks the CraftKit DSL so nested receivers do not leak into each other. */
@DslMarker
annotation class CraftDsl
