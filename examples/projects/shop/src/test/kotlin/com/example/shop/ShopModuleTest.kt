package com.example.shop

import com.example.economy.EconomyModule
import com.example.economy.api.EconomyService
import craftkit.api.ModuleDescription
import craftkit.testing.ModuleTestHarness
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ShopModuleTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterTest
    fun tearDown() = harness.close()

    private fun economyDescription() =
        ModuleDescription(
            "economy",
            "Economy",
            "1.0.0",
            EconomyModule::class.java.name,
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

    @Test
    fun `shop uses the economy service and survives an economy reload`() {
        harness.load(economyDescription()) { EconomyModule() }
        val shop = harness.load(ShopModule())
        val alice = harness.player("alice")

        harness.command(alice, "shop")
        assertEquals(27, alice.openInventory.topInventory.size)

        harness.reload("economy")
        val economy = shop.services().ref(EconomyService::class.java)
        assertEquals(100.0, economy.get().balance(alice.uniqueId))
    }
}
