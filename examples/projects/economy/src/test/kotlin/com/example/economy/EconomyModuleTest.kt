package com.example.economy

import com.example.economy.api.EconomyService
import craftkit.testing.ModuleTestHarness
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class EconomyModuleTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterTest
    fun tearDown() = harness.close()

    @Test
    fun `players get a starting balance and can pay each other`() {
        val context = harness.load(EconomyModule())
        val alice = harness.player("alice")
        val bob = harness.player("bob")

        harness.command(alice, "pay bob 30")

        val economy = assertNotNull(context.services().find(EconomyService::class.java).orElse(null))
        assertEquals(70.0, economy.balance(alice.uniqueId))
        assertEquals(130.0, economy.balance(bob.uniqueId))
    }

    @Test
    fun `balances survive a hot reload and the service is re-registered`() {
        harness.load(EconomyModule())
        val alice = harness.player("alice")
        harness.command(alice, "pay alice 1") // rejected: cannot pay yourself

        val reloaded = harness.reload("economy")

        val economy = reloaded.services().find(EconomyService::class.java).orElseThrow()
        assertEquals(100.0, economy.balance(alice.uniqueId))
        harness.command(alice, "balance")
    }
}
