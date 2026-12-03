package craftkit.extension.permissions

import net.luckperms.api.LuckPerms
import org.bukkit.Server
import org.bukkit.entity.Player

/**
 * LuckPerms adapter. Only loaded reflectively by [Permissions] when the LuckPerms plugin is enabled, so the
 * LuckPerms API classes are never touched on servers without it.
 */
internal class LuckPermsGroupResolver(
    server: Server,
) : GroupResolver {
    private val luckPerms: LuckPerms =
        checkNotNull(server.servicesManager.load(LuckPerms::class.java)) { "LuckPerms service is not registered" }

    override fun inGroup(
        player: Player,
        group: String,
    ): Boolean? {
        val user = luckPerms.userManager.getUser(player.uniqueId) ?: return null
        return user.getInheritedGroups(user.queryOptions).any { it.name.equals(group, ignoreCase = true) }
    }
}
