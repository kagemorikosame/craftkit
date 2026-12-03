package craftkit.extension.database

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.testing.ModuleTestHarness
import kotlinx.coroutines.runBlocking
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatabaseTest {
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

    private fun load(id: String = "economy"): ModuleContext = harness.load(EmptyModule(), ModuleTestHarness.describe(EmptyModule(), id))

    @Test
    fun `query runs on a pooled connection and the pool is closed on unload`() {
        val db = load().extension(Database::class.java)
        val pool = db.connect(DatabaseSettings("jdbc:h2:mem:economy;DB_CLOSE_DELAY=-1", maximumPoolSize = 2))
        assertEquals("craftkit-economy", pool.name)

        pool.withConnection { it.createStatement().use { st -> st.execute("CREATE TABLE coins(name VARCHAR(16), amount INT)") } }
        runBlocking {
            pool.transaction { conn ->
                conn.prepareStatement("INSERT INTO coins VALUES (?, ?)").use { st ->
                    st.setString(1, "alice")
                    st.setInt(2, 42)
                    st.executeUpdate()
                }
            }
        }
        val amount =
            runBlocking {
                pool.query { conn ->
                    conn.createStatement().use { st ->
                        st.executeQuery("SELECT amount FROM coins WHERE name = 'alice'").use { rs ->
                            rs.next()
                            rs.getInt(1)
                        }
                    }
                }
            }
        assertEquals(42, amount)
        assertEquals(listOf(pool), db.openPools)

        harness.unload("economy")
        assertTrue(pool.isClosed)
        assertFailsWith<IllegalStateException> { pool.withConnection { } }
    }

    @Test
    fun `failed transactions are rolled back`() {
        val pool = load().extension(Database::class.java).connect(DatabaseSettings("jdbc:h2:mem:rollback;DB_CLOSE_DELAY=-1"))
        pool.withConnection { it.createStatement().use { st -> st.execute("CREATE TABLE t(v INT)") } }
        assertFailsWith<IllegalStateException> {
            runBlocking {
                pool.transaction { conn ->
                    conn.createStatement().use { st -> st.executeUpdate("INSERT INTO t VALUES (1)") }
                    error("boom")
                }
            }
        }
        val count =
            pool.withConnection { c ->
                c.createStatement().use { st ->
                    st.executeQuery("SELECT COUNT(*) FROM t").use {
                        it.next()
                        it.getInt(1)
                    }
                }
            }
        assertEquals(0, count)
    }

    @Test
    fun `h2 file database lives in the data folder and survives a reload`() {
        val ctx = load()
        val first = ctx.extension(Database::class.java)
        val pool = first.connect(first.h2("data/economy"))
        pool.withConnection { it.createStatement().use { st -> st.execute("CREATE TABLE t(v INT); INSERT INTO t VALUES (7)") } }
        assertTrue(Files.exists(ctx.dataFolder().resolve("data/economy.mv.db")))

        val reloaded = harness.reload("economy").extension(Database::class.java)
        assertTrue(pool.isClosed)
        val second = reloaded.connect(reloaded.h2("data/economy"))
        val value =
            second.withConnection { c ->
                c.createStatement().use { st ->
                    st.executeQuery("SELECT v FROM t").use {
                        it.next()
                        it.getInt(1)
                    }
                }
            }
        assertEquals(7, value)
        assertFalse(second.isClosed)
    }

    @Test
    fun `settings are read from config`() {
        val db = load().extension(Database::class.java)
        val yaml =
            YamlConfiguration().apply {
                loadFromString(
                    """
                    remote:
                      url: jdbc:mysql://localhost:3306/mc
                      username: root
                      password: secret
                      pool-size: 4
                      properties:
                        useSSL: false
                    local:
                      type: sqlite
                      file: store.db
                    """.trimIndent(),
                )
            }
        val remote = db.fromConfig(yaml.getConfigurationSection("remote")!!)
        assertEquals(DatabaseSettings("jdbc:mysql://localhost:3306/mc", "root", "secret", 4, null, mapOf("useSSL" to "false")), remote)
        assertFalse("secret" in remote.toString())
        val local = db.fromConfig(yaml.getConfigurationSection("local")!!)
        assertTrue(local.jdbcUrl.startsWith("jdbc:sqlite:") && local.jdbcUrl.endsWith("economy/store.db"))
        assertEquals(1, local.maximumPoolSize)
        assertFailsWith<IllegalArgumentException> { db.sqlite("../escape.db") }
    }
}
