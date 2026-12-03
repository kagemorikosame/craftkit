package com.example.shop

import com.example.economy.api.EconomyService
import craftkit.extension.config.ConfigExtension
import craftkit.extension.config.typed
import craftkit.extension.gui.Gui
import craftkit.extension.gui.item
import craftkit.extension.permissions.Permissions
import craftkit.sdk.CraftModule
import craftkit.sdk.mm
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.bukkit.Material
import org.bukkit.inventory.ItemStack
import org.bukkit.permissions.PermissionDefault

@Serializable
data class ShopConfig(
    val title: String = "<dark_green>Shop",
    @SerialName("vip-discount") val vipDiscount: Double = 0.0,
    val items: List<Offer> = emptyList(),
)

@Serializable
data class Offer(
    val material: String,
    val price: Double,
)

class ShopModule :
    CraftModule({
        val config: ShopConfig = extension<ConfigExtension>().typed()
        val perms = extension<Permissions>()
        val gui = extension<Gui>()
        // Re-resolved on every use: keeps working when the Economy module is hot reloaded.
        val economy = service<EconomyService>()

        perms.register("shop.use", "Open the shop", PermissionDefault.TRUE)

        val menu =
            gui.menu(config.title, rows = 3) {
                border(item(Material.GRAY_STAINED_GLASS_PANE) { name(" ") })
                config.items.forEachIndexed { index, offer ->
                    val material = Material.matchMaterial(offer.material) ?: return@forEachIndexed
                    val icon =
                        item(material) {
                            name("<white>${offer.material.lowercase()}")
                            lore("<gray>Price: <gold>${offer.price}")
                        }
                    slot(10 + index, icon) { click ->
                        val buyer = click.player
                        val discount = if (perms.inGroup(buyer, "vip")) config.vipDiscount else 0.0
                        val price = offer.price * (1 - discount)
                        val eco = economy.find().orElse(null)
                        when {
                            eco == null -> {
                                buyer.sendMessage(mm("<red>Economy is unavailable right now."))
                            }

                            !eco.withdraw(buyer.uniqueId, price) -> {
                                buyer.sendMessage(mm("<red>Not enough money."))
                            }

                            else -> {
                                buyer.inventory.addItem(ItemStack.of(material))
                                buyer.sendMessage(mm("<green>Bought ${offer.material.lowercase()} for ${eco.currencySymbol()}$price"))
                            }
                        }
                    }
                }
            }

        command("shop", description = "Open the shop", permission = "shop.use") {
            menu.open(player)
        }

        onEnable { logger.info("Shop loaded with ${config.items.size} offer(s)") }
    })
