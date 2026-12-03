package craftkit.extension.gui

import craftkit.api.ModuleContext
import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player
import org.bukkit.event.EventPriority
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.inventory.Inventory
import java.util.logging.Level

/**
 * Chest menus for a module.
 *
 * ```kotlin
 * val gui = extension<Gui>()
 * val shop = gui.menu("<gold>Shop", rows = 3) {
 *     border(item(Material.GRAY_STAINED_GLASS_PANE) { name(" ") })
 *     slot(13, item(Material.DIAMOND) { name("<aqua>Diamond"); lore("<gray>Costs 100 coins"); glow() }) { click ->
 *         click.player.sendMessage("Bought!")
 *         click.close()
 *     }
 * }
 * command("shop") { shop.open(player) }
 * ```
 *
 * Items cannot be taken out of or moved into a menu. Every menu of the module that is still open is
 * closed when the module stops (or is hot reloaded), so no player keeps a stale inventory around.
 */
class Gui internal constructor(
    private val context: ExtensionContext,
) : Extension {
    private val module: ModuleContext get() = context.module()

    init {
        val events = module.events()
        context.resources().register(events.listen(InventoryClickEvent::class.java, EventPriority.HIGH, false, ::onClick))
        context.resources().register(events.listen(InventoryDragEvent::class.java, EventPriority.HIGH, false, ::onDrag))
        context.resources().register(events.listen(InventoryCloseEvent::class.java, ::onCloseEvent))
    }

    /**
     * Defines a chest menu with a MiniMessage [title] and [rows] (1-6) rows. The menu is a template:
     * every [Menu.open] creates a fresh inventory for the player.
     */
    fun menu(
        title: String,
        rows: Int = 3,
        block: MenuBuilder.() -> Unit,
    ): Menu {
        require(rows in 1..MAX_ROWS) { "rows must be between 1 and $MAX_ROWS (was $rows)" }
        val builder = MenuBuilder(rows).apply(block)
        return Menu(this, MiniMessage.miniMessage().deserialize(title), rows, builder.build())
    }

    /** Players of this module currently looking at one of its menus. */
    fun viewers(): List<Player> = module.server().onlinePlayers.filter { holderOf(it.openInventory.topInventory) != null }

    /** Closes every menu of this module (called automatically when the module stops). */
    fun closeAll() {
        viewers().forEach { it.closeInventory() }
    }

    override fun close() {
        closeAll()
    }

    internal fun open(
        menu: Menu,
        player: Player,
    ): Inventory {
        check(!context.resources().isClosed) { "The GUI extension of module ${module.id()} is closed" }
        val holder = MenuHolder(this, menu)
        val inventory = module.server().createInventory(holder, menu.rows * ROW_SIZE, menu.title)
        holder.attach(inventory)
        menu.slots.forEach { (index, slot) -> inventory.setItem(index, slot.item.clone()) }
        player.openInventory(inventory)
        return inventory
    }

    internal fun closeLater(player: Player) {
        module.scheduler().run {
            if (holderOf(player.openInventory.topInventory) != null) player.closeInventory()
        }
    }

    private fun holderOf(inventory: Inventory?): MenuHolder? {
        val holder = inventory?.holder as? MenuHolder ?: return null
        return holder.takeIf { it.owner === this }
    }

    private fun onClick(event: InventoryClickEvent) {
        val top = event.view.topInventory
        val holder = holderOf(top) ?: return
        event.isCancelled = true
        val player = event.whoClicked as? Player
        val handler = holder.menu.slots[event.slot]?.handler
        if (event.clickedInventory !== top || player == null || handler == null) return
        try {
            handler(MenuClick(this, player, event.click, event.slot, holder.menu, event))
        } catch (t: Throwable) {
            module.logger().log(Level.SEVERE, "Error in menu click handler (slot ${event.slot})", t)
        }
    }

    private fun onDrag(event: InventoryDragEvent) {
        val top = event.view.topInventory
        if (holderOf(top) == null) return
        if (event.rawSlots.any { it < top.size }) event.isCancelled = true
    }

    private fun onCloseEvent(event: InventoryCloseEvent) {
        val holder = holderOf(event.inventory) ?: return
        val player = event.player as? Player ?: return
        val onClose = holder.menu.onClose ?: return
        try {
            onClose(player)
        } catch (t: Throwable) {
            module.logger().log(Level.SEVERE, "Error in menu close handler", t)
        }
    }

    internal companion object {
        const val ROW_SIZE = 9
        const val MAX_ROWS = 6
    }
}

/** Creates [Gui] instances (registered through `META-INF/services`). */
class GuiFactory : ExtensionFactory<Gui> {
    override fun type(): Class<Gui> = Gui::class.java

    override fun create(context: ExtensionContext): Gui = Gui(context)
}
