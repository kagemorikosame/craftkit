package craftkit.runtime

import craftkit.api.command.CommandFailure
import craftkit.api.command.CommandSpec
import craftkit.testing.ModuleTestHarness
import org.bukkit.event.player.PlayerJoinEvent
import java.util.UUID
import java.util.logging.Logger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResourceScopeTest {
    @Test
    fun `resources close in reverse order and early-closed entries are removed`() {
        val order = mutableListOf<String>()
        val scope = ResourceScopeImpl("test", Logger.getAnonymousLogger())
        scope.register(AutoCloseable { order += "a" })
        val b = scope.track { order += "b" }
        scope.onClose { order += "c" }
        b.close()
        assertEquals(2, scope.size())
        scope.close()
        assertEquals(listOf("b", "c", "a"), order)
        scope.register(AutoCloseable { order += "late" })
        assertEquals("late", order.last(), "resources registered after close are closed immediately")
    }
}

class StateStoreTest {
    @Test
    fun `values survive a JSON round trip`() {
        val id = UUID.randomUUID()
        val store = StateStoreImpl()
        store.put("count", 3)
        store.put("player", id)
        store.put("balances", mapOf(id.toString() to 12.5))
        val restored = StateStoreImpl.fromJson(store.toJson())
        assertTrue(restored.isRestored)
        assertEquals(3, restored.getInt("count", 0))
        assertEquals(id, restored.getUuid("player").orElseThrow())
        assertEquals(12.5, (restored.getMap("balances")[id.toString()] as Number).toDouble())
    }

    @Test
    fun `module objects are rejected so no class loader can leak`() {
        assertFailsWith<IllegalArgumentException> { StateStoreImpl().put("bad", Any()) }
    }
}

class ModuleLifecycleTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterTest
    fun tearDown() = harness.close()

    @Test
    fun `listeners commands and tasks are released on reload`() {
        val joins = mutableListOf<String>()
        var ticks = 0
        val module =
            craftkit.api.Module { ctx ->
                ctx.events().listen(PlayerJoinEvent::class.java) { joins += it.player.name }
                ctx.commands().register(CommandSpec.builder("ping") { it.sender().sendMessage("pong") }.build())
                ctx.scheduler().runTimer(1, 1) { ticks++ }
            }
        val description = ModuleTestHarness.describe(module, "ping")
        harness.load(description) { module }
        repeat(10) { harness.reload("ping") }
        harness.player("alice")
        assertEquals(listOf("alice"), joins, "exactly one listener after 10 reloads")
        harness.tick(5)
        assertEquals(5, ticks, "exactly one timer after 10 reloads")
        val bob = harness.player("bob")
        assertTrue(harness.command(bob, "ping"))
        assertEquals("pong", bob.nextMessage())
        harness.unload("ping")
        harness.command(bob, "ping")
        assertFalse(bob.nextMessage().orEmpty().contains("pong"))
    }

    @Test
    fun `failing enable rolls back partial registrations`() {
        val module =
            craftkit.api.Module { ctx ->
                ctx.commands().register(CommandSpec.builder("broken") { }.build())
                throw IllegalStateException("boom")
            }
        assertFailsWith<ModuleLoadException> { harness.load(ModuleTestHarness.describe(module, "broken")) { module } }
        val ok = craftkit.api.Module { ctx -> ctx.commands().register(CommandSpec.builder("broken") { }.build()) }
        harness.load(ModuleTestHarness.describe(ok, "broken")) { ok } // name is free again
    }

    @Test
    fun `command failures are shown to the sender`() {
        val module =
            craftkit.api.Module { ctx ->
                ctx.commands().register(CommandSpec.builder("fail") { throw CommandFailure("nope") }.build())
            }
        harness.load(ModuleTestHarness.describe(module, "fail")) { module }
        val alice = harness.player("alice")
        harness.command(alice, "fail")
        assertTrue(alice.nextMessage().orEmpty().contains("nope"))
    }
}
