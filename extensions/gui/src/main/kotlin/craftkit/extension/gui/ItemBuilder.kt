package craftkit.extension.gui

import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.TextDecoration
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.meta.ItemMeta

/**
 * Builds an [ItemStack] with MiniMessage formatted name and lore.
 *
 * ```kotlin
 * val sword = item(Material.DIAMOND_SWORD) {
 *     name("<gold>Excalibur")
 *     lore("<gray>A legendary blade", "<red>+10 attack")
 *     amount = 1
 *     glow()
 * }
 * ```
 *
 * Names and lore lines are not italic unless the MiniMessage text says so.
 */
fun item(
    material: Material,
    block: ItemBuilder.() -> Unit = {},
): ItemStack = ItemBuilder(material).apply(block).build()

/** Receiver of [item]. */
@MenuDsl
class ItemBuilder internal constructor(
    private val material: Material,
) {
    private var name: Component? = null
    private val lore = mutableListOf<Component>()
    private var glow = false
    private val flags = mutableSetOf<ItemFlag>()
    private val metaEdits = mutableListOf<(ItemMeta) -> Unit>()

    /** Stack size. */
    var amount: Int = 1

    /** Sets the display name (MiniMessage). */
    fun name(miniMessage: String) {
        name = parse(miniMessage)
    }

    /** Sets the display name. */
    fun name(component: Component) {
        name = component
    }

    /** Appends lore lines (MiniMessage). */
    fun lore(vararg lines: String) {
        lines.mapTo(lore, ::parse)
    }

    /** Appends lore lines. */
    fun lore(lines: List<Component>) {
        lore += lines
    }

    /** Adds the enchantment glint without an enchantment. */
    fun glow(enabled: Boolean = true) {
        glow = enabled
    }

    /** Hides tooltip parts (attributes, enchantments, ...). */
    fun flags(vararg flags: ItemFlag) {
        this.flags += flags
    }

    /** Applies a custom edit to the item meta (custom model data, persistent data, ...). */
    fun meta(edit: (ItemMeta) -> Unit) {
        metaEdits += edit
    }

    internal fun build(): ItemStack {
        val stack = ItemStack.of(material, amount)
        stack.editMeta { meta ->
            name?.let { meta.displayName(it) }
            if (lore.isNotEmpty()) meta.lore(lore.toList())
            if (glow) meta.setEnchantmentGlintOverride(true)
            if (flags.isNotEmpty()) meta.addItemFlags(*flags.toTypedArray())
            metaEdits.forEach { it(meta) }
        }
        return stack
    }

    private fun parse(miniMessage: String): Component =
        MiniMessage
            .miniMessage()
            .deserialize(miniMessage)
            .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE)
}
