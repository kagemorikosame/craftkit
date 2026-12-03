package craftkit.extension.config

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.testing.ModuleTestHarness
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConfigExtensionTest {
    private lateinit var harness: ModuleTestHarness

    @Serializable
    data class Spawn(
        val world: String,
        val x: Double,
        val y: Int,
        val z: Double = 0.0,
    )

    @Serializable
    data class Settings(
        val greeting: String,
        @SerialName("max-homes") val maxHomes: Int,
        val spawn: Spawn,
        val worlds: List<String>,
        val motd: String = "default motd",
    )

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

    private fun load(): ModuleContext = harness.load(EmptyModule(), ModuleTestHarness.describe(EmptyModule(), "cfg"))

    @Test
    fun `copies the default resource and reads values`() {
        val ctx = load()
        val file = ctx.extension(ConfigExtension::class.java).yaml()
        assertTrue(Files.exists(ctx.dataFolder().resolve("config.yml")))
        assertEquals("<green>Hello", file.getString("greeting"))
        assertEquals(5, file.getInt("max-homes"))
        assertEquals(listOf("world", "world_nether"), file.getStringList("worlds"))
        assertEquals(setOf("world", "x", "y"), file.keys("spawn"))
    }

    @Test
    fun `decodes typed config and ignores unknown keys`() {
        val config = load().extension(ConfigExtension::class.java)
        val settings: Settings = config.typed()
        assertEquals(
            Settings("<green>Hello", 5, Spawn("world", 10.5, 64), listOf("world", "world_nether")),
            settings,
        )
    }

    @Test
    fun `defaults fill keys missing from the file and reload picks up edits`() {
        val ctx = load()
        val file = ctx.extension(ConfigExtension::class.java).yaml()
        Files.writeString(ctx.dataFolder().resolve("config.yml"), "greeting: Hi\n")
        file.reload()
        assertEquals("Hi", file.getString("greeting"))
        assertEquals(5, file.getInt("max-homes"))
        assertEquals("Hi", file.decode<Settings>().greeting)
        assertEquals(64, file.decode<Settings>().spawn.y)
    }

    @Test
    fun `files without a bundled default are created on save`() {
        val ctx = load()
        val file = ctx.extension(ConfigExtension::class.java).yaml("data/players.yml")
        assertFalse(file.contains("alice"))
        assertNull(file.getString("alice"))
        file.set("alice.coins", 10)
        file.save()
        val reloaded = ctx.extension(ConfigExtension::class.java).yaml("data/players.yml").reload()
        assertEquals(10, reloaded.getInt("alice.coins"))
        assertTrue(Files.exists(ctx.dataFolder().resolve("data/players.yml")))
    }

    @Test
    fun `a reloaded module gets a fresh extension`() {
        val first = load().extension(ConfigExtension::class.java)
        val second = harness.reload("cfg").extension(ConfigExtension::class.java)
        assertNotSame(first, second)
        assertEquals("<green>Hello", second.yaml().getString("greeting"))
    }
}
