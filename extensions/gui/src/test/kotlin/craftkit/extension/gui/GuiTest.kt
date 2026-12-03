package craftkit.extension.gui

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.testing.ModuleTestHarness
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryType
import org.bukkit.inventory.Inventory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Suppress("DEPRECATION") // MockBukkit marks simulateInventoryClick as deprecated (still the supported way)
class GuiTest {
    private lateinit var harness: ModuleTestHarness

    private class EmptyModule : Module {
        override fun enable(context: ModuleContext) = Unit
    }

    @BeforeEach
    fun setUp() {
        harness = ModuleTestHarness.start()
    }

    @AfterEach
    fun tearDown() {
        harness.close()
    }

    private fun load(id: String = "shop"): ModuleContext = harness.load(EmptyModule(), ModuleTestHarness.describe(EmptyModule(), id))

    private fun plain(component: net.kyori.adventure.text.Component?) =
        component?.let { PlainTextComponentSerializer.plainText().serialize(it) }

    @Test
    fun `click is cancelled and the slot handler is invoked`() {
        val gui = load().extension(Gui::class.java)
        val clicks = mutableListOf<MenuClick>()
        val menu =
            gui.menu("<gold>Shop", rows = 3) {
                slot(13, item(Material.DIAMOND) { name("<aqua>Diamond") }) { clicks += it }
            }
        val alice = harness.player("alice")
        menu.open(alice)
        val view = alice.openInventory
        assertSame(menu, (view.topInventory.holder as MenuHolder).menu)
        assertEquals(27, view.topInventory.size)

        val event = alice.simulateInventoryClick(view, ClickType.SHIFT_LEFT, 13)
        assertTrue(event.isCancelled)
        assertEquals(1, clicks.size)
        assertSame(alice, clicks[0].player)
        assertEquals(ClickType.SHIFT_LEFT, clicks[0].clickType)
        assertEquals(13, clicks[0].slot)

        val empty = alice.simulateInventoryClick(view, ClickType.LEFT, 0)
        assertTrue(empty.isCancelled)
        assertEquals(1, clicks.size)
    }

    @Test
    fun `close from a click handler closes the menu on the next tick`() {
        val gui = load().extension(Gui::class.java)
        var closedBy: String? = null
        val menu =
            gui.menu("Confirm", rows = 1) {
                slot(4, item(Material.LIME_WOOL)) { it.close() }
                onClose { closedBy = it.name }
            }
        val alice = harness.player("alice")
        menu.open(alice)
        alice.simulateInventoryClick(alice.openInventory, ClickType.LEFT, 4)
        assertEquals(listOf(alice), gui.viewers())
        harness.tick()
        assertTrue(gui.viewers().isEmpty())
        assertNotEquals(InventoryType.CHEST, (alice.openInventory.topInventory as Inventory?)?.type)
        assertEquals("alice", closedBy)
    }

    @Test
    fun `open menus are closed when the module is unloaded`() {
        val gui = load().extension(Gui::class.java)
        val menu = gui.menu("<red>Menu", rows = 6) { fill(item(Material.STONE)) }
        val alice = harness.player("alice")
        val bob = harness.player("bob")
        menu.open(alice)
        menu.open(bob)
        assertEquals(2, gui.viewers().size)

        harness.unload("shop")

        assertFalse(alice.openMenu() != null)
        assertFalse(bob.openMenu() != null)
    }

    @Test
    fun `menus of another module are left alone`() {
        val shop = load("shop").extension(Gui::class.java)
        val other = load("other").extension(Gui::class.java)
        val alice = harness.player("alice")
        other.menu("Other", rows = 1) {}.open(alice)
        assertTrue(shop.viewers().isEmpty())

        harness.unload("shop")
        assertTrue(alice.openMenu() != null)
        harness.unload("other")
        assertFalse(alice.openMenu() != null)
    }

    @Test
    fun `fill and border only use empty slots`() {
        val gui = load().extension(Gui::class.java)
        val menu =
            gui.menu("Layout", rows = 3) {
                slot(1, 4, item(Material.EMERALD))
                slot(0, item(Material.BARRIER))
                border(item(Material.GLASS_PANE))
            }
        assertEquals(Material.BARRIER, menu.itemAt(0)?.type)
        assertEquals(Material.GLASS_PANE, menu.itemAt(8)?.type)
        assertEquals(Material.GLASS_PANE, menu.itemAt(9)?.type)
        assertEquals(Material.EMERALD, menu.itemAt(13)?.type)
        assertNull(menu.itemAt(10))
        assertEquals(Material.GLASS_PANE, menu.itemAt(26)?.type)
    }

    @Test
    fun `item builder applies MiniMessage name, lore, amount and glow`() {
        load()
        val stack =
            item(Material.DIAMOND_SWORD) {
                name("<gold>Excalibur")
                lore("<gray>Line 1", "<gray>Line 2")
                amount = 2
                glow()
            }
        assertEquals(2, stack.amount)
        val meta = stack.itemMeta
        assertEquals("Excalibur", plain(meta.displayName()))
        assertEquals(TextDecoration.State.FALSE, meta.displayName()!!.decoration(TextDecoration.ITALIC))
        assertEquals(listOf("Line 1", "Line 2"), meta.lore()!!.map { plain(it) })
        assertTrue(meta.enchantmentGlintOverride)
    }
}

/** MockBukkit returns a null top inventory after closing, although Paper declares it non-null. */
private fun Player.openMenu(): MenuHolder? = (openInventory.topInventory as Inventory?)?.holder as? MenuHolder
