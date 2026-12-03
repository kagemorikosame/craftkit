package craftkit.testing

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.api.ModuleDescription
import craftkit.api.RuntimeMode
import craftkit.runtime.CommandBridge
import craftkit.runtime.DescriptorParser
import craftkit.runtime.LocalServiceBackend
import craftkit.runtime.ModuleHost
import craftkit.runtime.ModuleInstance
import craftkit.runtime.ServiceBackend
import craftkit.runtime.StateStoreImpl
import org.bukkit.command.CommandSender
import org.bukkit.plugin.Plugin
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import java.nio.file.Path

/**
 * Boots a MockBukkit server and runs CraftKit modules in it, including simulated hot reloads.
 *
 * ```kotlin
 * ModuleTestHarness.start().use { h ->
 *     h.load(EconomyModule())
 *     val alice = h.player("alice")
 *     h.command(alice, "balance")
 *     h.reload("economy")       // state survives, listeners are not duplicated
 * }
 * ```
 */
class ModuleTestHarness private constructor(
    val server: ServerMock,
    val plugin: Plugin,
) : AutoCloseable {
    private val host = TestHost(plugin)
    private val modules = LinkedHashMap<String, Pair<ModuleInstance, () -> Module>>()

    /** Loads [module] using `craftkit.yml` from the test class path when [description] is not given. */
    @JvmOverloads
    fun load(
        module: Module,
        description: ModuleDescription = descriptorFromClasspath(module.javaClass.classLoader) ?: describe(module),
    ): ModuleContext = load(description) { module }

    /** Loads a module created by [factory] (called again on each [reload]). */
    fun load(
        description: ModuleDescription,
        factory: () -> Module,
    ): ModuleContext {
        check(description.id !in modules) { "Module ${description.id} already loaded" }
        val instance = ModuleInstance(description, javaClass.classLoader, host, StateStoreImpl(), factory)
        instance.enable()
        modules[description.id] = instance to factory
        return instance.context!!
    }

    /** Simulates a DevHost hot reload: disables, round-trips the state through JSON and enables again. */
    fun reload(id: String): ModuleContext {
        val (old, factory) = modules.remove(id) ?: error("Module $id is not loaded")
        old.disable()
        val state = if (old.description.preserveState) StateStoreImpl.fromJson(old.state.toJson()) else StateStoreImpl()
        val fresh = ModuleInstance(old.description, javaClass.classLoader, host, state, factory)
        fresh.enable()
        modules[id] = fresh to factory
        return fresh.context!!
    }

    /** Disables a module. */
    fun unload(id: String) {
        modules.remove(id)?.first?.disable()
    }

    /** Context of a loaded module. */
    fun context(id: String): ModuleContext = modules[id]?.first?.context ?: error("Module $id is not loaded")

    /** Adds a fake player. */
    fun player(name: String): PlayerMock = server.addPlayer(name)

    /** Runs a command line (without slash) as [sender]. */
    fun command(
        sender: CommandSender,
        line: String,
    ): Boolean = server.dispatchCommand(sender, line)

    /** Advances the scheduler. */
    fun tick(ticks: Long = 1) {
        server.scheduler.performTicks(ticks)
    }

    override fun close() {
        modules.values
            .map { it.first }
            .asReversed()
            .forEach { it.disable() }
        modules.clear()
        host.commands.shutdown()
        MockBukkit.unmock()
    }

    private class TestHost(
        override val plugin: Plugin,
    ) : ModuleHost {
        override val mode = RuntimeMode.TEST
        override val services: ServiceBackend = LocalServiceBackend(plugin)

        // Same as DevHost: stable command entry points across reloads.
        override val commands = CommandBridge(plugin, "craftkit", removeWhenUnbound = false)

        override fun dataFolder(description: ModuleDescription): Path = plugin.dataFolder.toPath().resolve(description.id)
    }

    companion object {
        /** Starts MockBukkit (call [close] at the end of the test). */
        @JvmStatic
        fun start(): ModuleTestHarness {
            if (MockBukkit.isMocked()) MockBukkit.unmock()
            val server = MockBukkit.mock()
            val plugin = MockBukkit.createMockPlugin("CraftKitTest")
            return ModuleTestHarness(server, plugin)
        }

        /** Minimal description for a module without craftkit.yml. */
        @JvmStatic
        @JvmOverloads
        fun describe(
            module: Module,
            id: String =
                module.javaClass.simpleName
                    .lowercase()
                    .removeSuffix("module")
                    .ifEmpty { "test" },
        ): ModuleDescription =
            ModuleDescription(
                id,
                null,
                "test",
                module.javaClass.name,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                true,
                true,
            )

        private fun descriptorFromClasspath(loader: ClassLoader): ModuleDescription? =
            loader.getResourceAsStream(DescriptorParser.FILE_NAME)?.use { DescriptorParser.parse(it.reader().readText()) }
    }
}
