package craftkit.extension.permissions

import craftkit.api.ModuleContext
import craftkit.api.extension.Extension
import craftkit.api.extension.ExtensionContext
import craftkit.api.extension.ExtensionFactory
import org.bukkit.Server
import org.bukkit.entity.Player
import org.bukkit.permissions.Permission
import org.bukkit.permissions.PermissionDefault
import java.util.concurrent.CopyOnWriteArrayList
import java.util.logging.Level

/**
 * Permission nodes and group checks for a module.
 *
 * ```kotlin
 * val perms = extension<Permissions>()
 * perms.register("shop.use", "Open the shop", PermissionDefault.TRUE)
 * perms.register("shop.admin", "Manage the shop", PermissionDefault.OP)
 *
 * command("shop") {
 *     if (!perms.has(player, "shop.use")) return@command reply("<red>No permission")
 *     if (perms.inGroup(player, "vip")) reply("<gold>VIP discount applied")
 * }
 * ```
 *
 * Registered permissions are removed from the server when the module stops, so a hot reload can change
 * descriptions and defaults. [inGroup] asks LuckPerms when the LuckPerms plugin is enabled and falls back
 * to the conventional `group.<name>` permission otherwise; LuckPerms is never required at runtime.
 */
class Permissions internal constructor(
    private val context: ExtensionContext,
) : Extension {
    private val module: ModuleContext get() = context.module()
    private val server: Server get() = module.server()
    private val registered = CopyOnWriteArrayList<Permission>()

    @Volatile
    private var luckPerms: GroupResolver? = null

    /** Permissions registered by this module that are still active. */
    val permissions: List<Permission> get() = registered.toList()

    /** `true` when group checks are answered by LuckPerms. */
    val isLuckPermsAvailable: Boolean get() = luckPermsResolver() != null

    /**
     * Registers [node] with the server (visible to permission plugins and `/permissions`), removing any
     * permission with the same name left behind by a previous load. Removed again when the module stops.
     */
    fun register(
        node: String,
        description: String = "",
        default: PermissionDefault = PermissionDefault.OP,
        children: Map<String, Boolean> = emptyMap(),
    ): Permission {
        check(!context.resources().isClosed) { "The permissions extension of module ${module.id()} is closed" }
        val permission = Permission(node, description, default, children)
        val pluginManager = server.pluginManager
        pluginManager.getPermission(node)?.let { existing ->
            module.logger().fine("Replacing existing permission $node")
            pluginManager.removePermission(existing)
        }
        pluginManager.addPermission(permission)
        registered += permission
        context.resources().onClose { unregister(permission) }
        return permission
    }

    /** `true` when [player] has [node] (permission plugins, operators and defaults are honoured). */
    fun has(
        player: Player,
        node: String,
    ): Boolean = player.hasPermission(node)

    /**
     * `true` when [player] is a member of [group] (directly or inherited). Uses LuckPerms when it is enabled,
     * otherwise checks the `group.<name>` permission.
     */
    fun inGroup(
        player: Player,
        group: String,
    ): Boolean {
        val resolver = luckPermsResolver()
        if (resolver != null) {
            try {
                resolver.inGroup(player, group)?.let { return it }
            } catch (e: LinkageError) {
                module.logger().log(Level.WARNING, "LuckPerms API is not usable, falling back to group.<name> permissions", e)
                luckPerms = null
            }
        }
        return player.hasPermission("group.${group.lowercase()}")
    }

    override fun close() {
        registered.toList().forEach(::unregister)
        luckPerms = null
    }

    private fun unregister(permission: Permission) {
        if (!registered.remove(permission)) return
        val pluginManager = server.pluginManager
        if (pluginManager.getPermission(permission.name) === permission) pluginManager.removePermission(permission)
        server.onlinePlayers.forEach { it.recalculatePermissions() }
    }

    /** Loads the LuckPerms adapter lazily, only when the LuckPerms plugin is enabled. */
    private fun luckPermsResolver(): GroupResolver? {
        if (!server.pluginManager.isPluginEnabled(LUCKPERMS_PLUGIN)) {
            luckPerms = null
            return null
        }
        luckPerms?.let { return it }
        val resolver =
            try {
                Class
                    .forName(ADAPTER_CLASS, true, Permissions::class.java.classLoader)
                    .getDeclaredConstructor(Server::class.java)
                    .newInstance(server) as GroupResolver
            } catch (e: ReflectiveOperationException) {
                module.logger().log(Level.WARNING, "Could not connect to LuckPerms", e.cause ?: e)
                null
            } catch (e: LinkageError) {
                module.logger().log(Level.WARNING, "LuckPerms API is not visible to module ${module.id()}", e)
                null
            }
        luckPerms = resolver
        return resolver
    }

    private companion object {
        const val LUCKPERMS_PLUGIN = "LuckPerms"
        const val ADAPTER_CLASS = "craftkit.extension.permissions.LuckPermsGroupResolver"
    }
}

/** Group lookup strategy (implemented by the optional LuckPerms adapter). */
internal interface GroupResolver {
    /** Group membership, or `null` when the resolver has no answer (e.g. user not loaded). */
    fun inGroup(
        player: Player,
        group: String,
    ): Boolean?
}

/** Creates [Permissions] instances (registered through `META-INF/services`). */
class PermissionsFactory : ExtensionFactory<Permissions> {
    override fun type(): Class<Permissions> = Permissions::class.java

    override fun create(context: ExtensionContext): Permissions = Permissions(context)
}
