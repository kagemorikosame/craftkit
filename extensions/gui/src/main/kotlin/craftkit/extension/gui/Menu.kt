package craftkit.extension.gui

import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import org.bukkit.inventory.ItemStack

/** Handler invoked when a player clicks a menu slot. */
typealias ClickHandler = (MenuClick) -> Unit

/** A menu definition created by [Gui.menu]. Open it for any number of players with [open]. */
class Menu internal constructor(
    private val gui: Gui,
    /** Title of the menu window. */
    val title: Component,
    /** Number of rows (1-6). */
    val rows: Int,
    content: MenuContent,
) {
    internal val slots: Map<Int, MenuSlot> = content.slots
    internal val onClose: ((Player) -> Unit)? = content.onClose

    /** Number of slots (`rows * 9`). */
    val size: Int get() = rows * Gui.ROW_SIZE

    /** Opens a fresh copy of this menu for [player] and returns its inventory. */
    fun open(player: Player): Inventory = gui.open(this, player)

    /** Item shown in [slot], if any. */
    fun itemAt(slot: Int): ItemStack? = slots[slot]?.item?.clone()
}

/**
 * Information about a click in a menu.
 *
 * @property player the player who clicked
 * @property clickType left / right / shift click, ...
 * @property slot clicked slot index in the menu
 * @property menu the menu that was clicked
 */
class MenuClick internal constructor(
    private val gui: Gui,
    val player: Player,
    val clickType: ClickType,
    val slot: Int,
    val menu: Menu,
    /** The underlying (already cancelled) Bukkit event. */
    val event: InventoryClickEvent,
) {
    /** `true` for left clicks (including shift + left). */
    val isLeftClick: Boolean get() = clickType.isLeftClick

    /** `true` for right clicks (including shift + right). */
    val isRightClick: Boolean get() = clickType.isRightClick

    /** Closes the menu on the next tick (closing during the click event is unsafe). */
    fun close() {
        gui.closeLater(player)
    }

    /** Replaces the item shown in [slot] for this viewer only. */
    fun setItem(
        slot: Int,
        item: ItemStack?,
    ) {
        event.view.topInventory.setItem(slot, item)
    }
}

/** Builder receiver of [Gui.menu]. Later calls overwrite earlier ones for the same slot. */
@MenuDsl
class MenuBuilder internal constructor(
    /** Number of rows of the menu being built. */
    val rows: Int,
) {
    private val slots = LinkedHashMap<Int, MenuSlot>()
    private var onClose: ((Player) -> Unit)? = null

    /** Number of slots of the menu. */
    val size: Int get() = rows * Gui.ROW_SIZE

    /** Puts [item] in slot [index] (0 based); [onClick] runs when a player clicks it. */
    fun slot(
        index: Int,
        item: ItemStack,
        onClick: ClickHandler? = null,
    ) {
        require(index in 0 until size) { "slot $index is outside the menu (0..${size - 1})" }
        slots[index] = MenuSlot(item.clone(), onClick)
    }

    /** Puts [item] at [row] / [column] (both 0 based). */
    fun slot(
        row: Int,
        column: Int,
        item: ItemStack,
        onClick: ClickHandler? = null,
    ) {
        require(column in 0 until Gui.ROW_SIZE) { "column must be between 0 and 8 (was $column)" }
        slot(row * Gui.ROW_SIZE + column, item, onClick)
    }

    /** Puts [item] in every slot that is still empty. */
    fun fill(item: ItemStack) {
        for (index in 0 until size) {
            if (index !in slots) slots[index] = MenuSlot(item.clone(), null)
        }
    }

    /** Puts [item] in the empty slots of the outer border (first/last row and first/last column). */
    fun border(item: ItemStack) {
        for (index in 0 until size) {
            val row = index / Gui.ROW_SIZE
            val column = index % Gui.ROW_SIZE
            val edge = row == 0 || row == rows - 1 || column == 0 || column == Gui.ROW_SIZE - 1
            if (edge && index !in slots) slots[index] = MenuSlot(item.clone(), null)
        }
    }

    /** Runs [handler] when a player closes this menu (also when the module stops). */
    fun onClose(handler: (Player) -> Unit) {
        onClose = handler
    }

    internal fun build(): MenuContent = MenuContent(LinkedHashMap(slots), onClose)
}

/** DSL marker of the GUI builders. */
@DslMarker
annotation class MenuDsl

internal class MenuSlot(
    val item: ItemStack,
    val handler: ClickHandler?,
)

internal class MenuContent(
    val slots: Map<Int, MenuSlot>,
    val onClose: ((Player) -> Unit)?,
)

/** Inventory holder identifying menu inventories and the [Gui] (module) that owns them. */
internal class MenuHolder(
    val owner: Gui,
    val menu: Menu,
) : InventoryHolder {
    private var inventory: Inventory? = null

    fun attach(inventory: Inventory) {
        this.inventory = inventory
    }

    override fun getInventory(): Inventory = checkNotNull(inventory) { "Menu inventory not created yet" }
}
