package craftkit.devhost

import org.bukkit.event.player.PlayerJoinEvent
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import javax.tools.ToolProvider
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Builds real module JARs at test time and drives [ModuleManager] like DevHost does on a server:
 * isolated class loaders, reloads, dependent reloads, rollback and class loader garbage collection.
 */
class HotReloadTest {
    private lateinit var server: ServerMock
    private lateinit var plugin: CraftKitDevHostPlugin
    private lateinit var manager: ModuleManager
    private lateinit var work: Path

    @BeforeTest
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.load(CraftKitDevHostPlugin::class.java)
        manager = plugin.manager
        work = Files.createTempDirectory("craftkit-hotreload")
    }

    @AfterTest
    fun tearDown() {
        MockBukkit.unmock()
        work.toFile().deleteRecursively()
    }

    private val modulesDir get() = plugin.dataFolder.toPath().resolve("modules")

    private fun joinListeners() = PlayerJoinEvent.getHandlerList().registeredListeners.size

    @Test
    fun `fifty reloads keep exactly one listener and release old class loaders`() {
        deploy("greeter", version = 1)
        manager.loadAll()
        assertEquals(1, manager.loadedModules().size)
        val baseline = joinListeners()

        repeat(50) { manager.reload(listOf("greeter")) }

        assertEquals(baseline, joinListeners(), "listeners must not be duplicated")
        val generation = manager.loadedModules().single().generation
        assertEquals(51, generation)
        assertTrue(manager.leaks.check().isEmpty(), "retired class loaders must be garbage collected")
        val player = server.addPlayer("alice")
        assertEquals("greeter v1", player.nextMessage())
    }

    @Test
    fun `changed jar is hot swapped and state is preserved`() {
        deploy("greeter", version = 1)
        manager.loadAll()
        server.addPlayer("alice")
        deploy("greeter", version = 2)
        manager.sync()
        val bob = server.addPlayer("bob")
        assertEquals("greeter v2", bob.nextMessage())
        val state =
            manager
                .loadedModules()
                .single()
                .instance.state
        assertEquals(2, state.getInt("joins", 0), "join counter survived the reload")
    }

    @Test
    fun `failing new generation rolls back to the running one`() {
        deploy("greeter", version = 1)
        manager.loadAll()
        deploy("greeter", version = 2, failOnEnable = true)
        manager.sync()
        val module = manager.loadedModules().single()
        assertEquals(1, module.generation, "previous generation restored")
        assertEquals("greeter v1", server.addPlayer("alice").nextMessage())
    }

    @Test
    fun `reloading a provider reloads modules that depend on it`() {
        deploy("greeter", version = 1)
        deploy("fan", version = 1, dependsOn = "greeter")
        manager.loadAll()
        assertEquals(setOf("greeter", "fan"), manager.loadedModules().map { it.id }.toSet())
        manager.reload(listOf("greeter"))
        val generations = manager.loadedModules().associate { it.id to it.generation }
        assertTrue(generations.getValue("fan") > 2, "dependent was reloaded too: $generations")
    }

    /** Compiles a tiny Java module and writes `<id>.jar` into the DevHost modules directory. */
    private fun deploy(
        id: String,
        version: Int,
        failOnEnable: Boolean = false,
        dependsOn: String? = null,
    ) {
        val pkg = "test.$id.v$version"
        val src = work.resolve("src-$id-$version-${System.nanoTime()}").createDirectories()
        val classes = work.resolve("classes-$id-$version-${System.nanoTime()}").createDirectories()
        val file = src.resolve("Main.java")
        file.writeText(
            """
            package $pkg;
            public class Main implements craftkit.api.Module {
              @Override public void enable(craftkit.api.ModuleContext ctx) {
                ${if (failOnEnable) "if (true) throw new IllegalStateException(\"boom\");" else ""}
                ctx.events().listen(org.bukkit.event.player.PlayerJoinEvent.class, e -> {
                  ctx.state().put("joins", ctx.state().getInt("joins", 0) + 1);
                  e.getPlayer().sendMessage("$id v$version");
                });
              }
            }
            """.trimIndent(),
        )
        val compiler = ToolProvider.getSystemJavaCompiler()
        val classpath = System.getProperty("java.class.path")
        val result = compiler.run(null, null, null, "-cp", classpath, "-d", classes.toString(), file.toString())
        check(result == 0) { "compilation failed" }
        val descriptor =
            buildString {
                appendLine("id: $id")
                appendLine("version: $version.0.0")
                appendLine("main: $pkg.Main")
                if (dependsOn != null) appendLine("dependencies:\n  modules:\n    required: [$dependsOn]")
            }
        Files.createDirectories(modulesDir)
        JarOutputStream(Files.newOutputStream(modulesDir.resolve("$id.jar"))).use { jar ->
            jar.putNextEntry(JarEntry("craftkit.yml"))
            jar.write(descriptor.toByteArray())
            classes.toFile().walkTopDown().filter(File::isFile).forEach { f ->
                jar.putNextEntry(JarEntry(f.relativeTo(classes.toFile()).invariantSeparatorsPath))
                jar.write(f.readBytes())
            }
        }
    }
}
