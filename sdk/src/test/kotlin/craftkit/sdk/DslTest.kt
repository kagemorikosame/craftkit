package craftkit.sdk

import craftkit.testing.ModuleTestHarness
import org.bukkit.event.player.PlayerJoinEvent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CounterModule :
    CraftModule({
        var joins by state.int("joins")
        event<PlayerJoinEvent> { joins++ }
        command("hello", "hi") { reply("<green>Hello ${arg(0) ?: sender.name}") }
        commandGroup("eco") {
            sub("add", usage = "<n>") { reply("added ${intArg(0, "n")}") }
        }
        repeatTask(period = 2.ticks) { state.put("ticks", state.getInt("ticks", 0) + 1) }
    })

class DslTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterTest
    fun tearDown() = harness.close()

    @Test
    fun `dsl registers events commands tasks and state delegates`() {
        val ctx = harness.load(CounterModule(), ModuleTestHarness.describe(CounterModule(), "counter"))
        val alice = harness.player("alice")
        assertEquals(1, ctx.state().getInt("joins", 0))

        harness.command(alice, "hi Bob")
        assertTrue(alice.nextMessage().orEmpty().endsWith("Hello Bob"))
        harness.command(alice, "eco add 5")
        assertTrue(alice.nextMessage().orEmpty().endsWith("added 5"))
        harness.command(alice, "eco add x")
        assertTrue(alice.nextMessage().orEmpty().contains("integer"))

        harness.tick(4)
        assertEquals(2, ctx.state().getInt("ticks", 0))

        val reloaded = harness.reload("counter")
        harness.player("bob")
        assertEquals(2, reloaded.state().getInt("joins", 0))
    }

    @Test
    fun `durations convert to ticks`() {
        assertEquals(
            20L,
            kotlin.time.Duration
                .parse("1s")
                .toTicks()
                .value,
        )
        assertEquals(Ticks(40), 40.ticks)
    }
}
