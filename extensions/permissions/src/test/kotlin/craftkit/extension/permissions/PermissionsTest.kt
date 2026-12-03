package craftkit.extension.permissions

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.testing.ModuleTestHarness
import net.luckperms.api.LuckPerms
import net.luckperms.api.model.group.Group
import net.luckperms.api.model.user.User
import net.luckperms.api.model.user.UserManager
import org.bukkit.permissions.PermissionDefault
import org.bukkit.plugin.ServicePriority
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PermissionsTest {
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

    private fun load(): ModuleContext = harness.load(EmptyModule(), ModuleTestHarness.describe(EmptyModule(), "shop"))

    @Test
    fun `permissions are registered and removed with the module`() {
        val perms = load().extension(Permissions::class.java)
        val use = perms.register("shop.use", "Open the shop", PermissionDefault.TRUE)
        perms.register("shop.admin", "Manage the shop", PermissionDefault.OP, mapOf("shop.use" to true))
        val pluginManager = harness.server.pluginManager
        assertSame(use, pluginManager.getPermission("shop.use"))
        assertEquals("Manage the shop", pluginManager.getPermission("shop.admin")?.description)
        assertEquals(2, perms.permissions.size)

        harness.unload("shop")

        assertNull(pluginManager.getPermission("shop.use"))
        assertNull(pluginManager.getPermission("shop.admin"))
    }

    @Test
    fun `reloading the module re-registers permissions`() {
        load().extension(Permissions::class.java).register("shop.use", "v1")
        harness.reload("shop").extension(Permissions::class.java).register("shop.use", "v2")
        assertEquals(
            "v2",
            harness.server.pluginManager
                .getPermission("shop.use")
                ?.description,
        )
    }

    @Test
    fun `has honours defaults and attachments`() {
        val ctx = load()
        val perms = ctx.extension(Permissions::class.java)
        perms.register("shop.use", default = PermissionDefault.TRUE)
        perms.register("shop.admin", default = PermissionDefault.OP)
        val alice = harness.player("alice")
        assertTrue(perms.has(alice, "shop.use"))
        assertFalse(perms.has(alice, "shop.admin"))
        alice.addAttachment(ctx.plugin(), "shop.admin", true)
        assertTrue(perms.has(alice, "shop.admin"))
    }

    @Test
    fun `inGroup falls back to group permissions without LuckPerms`() {
        val ctx = load()
        val perms = ctx.extension(Permissions::class.java)
        val alice = harness.player("alice")
        assertFalse(perms.isLuckPermsAvailable)
        assertFalse(perms.inGroup(alice, "vip"))
        alice.addAttachment(ctx.plugin(), "group.vip", true)
        assertTrue(perms.inGroup(alice, "VIP"))
    }

    @Test
    fun `inGroup asks LuckPerms when the plugin is enabled`() {
        val perms = load().extension(Permissions::class.java)
        val alice = harness.player("alice")
        val bob = harness.player("bob")
        val luckPermsPlugin = MockBukkit.createMockPlugin("LuckPerms")
        harness.server.servicesManager.register(
            LuckPerms::class.java,
            fakeLuckPerms(mapOf(alice.uniqueId to listOf("default", "vip"))),
            luckPermsPlugin,
            ServicePriority.Normal,
        )

        assertTrue(perms.isLuckPermsAvailable)
        assertTrue(perms.inGroup(alice, "vip"))
        assertFalse(perms.inGroup(alice, "admin"))
        // bob is not loaded in LuckPerms: falls back to the group.<name> permission
        assertFalse(perms.inGroup(bob, "vip"))
        assertNotNull(harness.server.pluginManager.getPlugin("LuckPerms"))
    }

    private fun fakeLuckPerms(groups: Map<UUID, List<String>>): LuckPerms {
        fun group(name: String) = proxy<Group> { method, _ -> if (method == "getName") name else null }

        fun user(names: List<String>) =
            proxy<User> { method, _ ->
                when (method) {
                    "getInheritedGroups" -> names.map(::group)
                    else -> null
                }
            }
        val userManager =
            proxy<UserManager> { method, args ->
                if (method == "getUser" && args?.firstOrNull() is UUID) groups[args[0]]?.let(::user) else null
            }
        return proxy { method, _ -> if (method == "getUserManager") userManager else null }
    }

    private inline fun <reified T> proxy(crossinline answer: (String, Array<out Any?>?) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { self, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(self)
                "equals" -> self === args?.get(0)
                "toString" -> "Fake${T::class.java.simpleName}"
                else -> answer(method.name, args)
            }
        } as T
}
