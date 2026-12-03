package {{package}}

import craftkit.testing.ModuleTestHarness
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class {{className}}Test {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterTest
    fun tearDown() = harness.close()

    @Test
    fun `join counter survives a hot reload`() {
        val context = harness.load({{className}}())
        harness.player("alice")
        assertEquals(1, context.state().getInt("joins", 0))

        val reloaded = harness.reload("{{id}}")
        harness.player("bob")
        assertEquals(2, reloaded.state().getInt("joins", 0))
    }
}
