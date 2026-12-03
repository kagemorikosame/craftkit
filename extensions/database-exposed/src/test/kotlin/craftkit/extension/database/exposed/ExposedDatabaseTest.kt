package craftkit.extension.database.exposed

import craftkit.api.Module
import craftkit.api.ModuleContext
import craftkit.extension.database.Database
import craftkit.extension.database.DatabaseSettings
import craftkit.testing.ModuleTestHarness
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.TransactionManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class ExposedDatabaseTest {
    private lateinit var harness: ModuleTestHarness

    private object Players : Table("players") {
        val name = varchar("name", 16)
        val coins = integer("coins").default(0)
        override val primaryKey = PrimaryKey(name)
    }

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

    private fun load(): ModuleContext = harness.load(EmptyModule(), ModuleTestHarness.describe(EmptyModule(), "economy"))

    @Test
    fun `transactions run against the module pool`() {
        val ctx = load()
        val exposed = ctx.extension(ExposedDatabase::class.java)
        val connection = exposed.connect(DatabaseSettings("jdbc:h2:mem:exposed;DB_CLOSE_DELAY=-1"))
        assertEquals("craftkit-economy", connection.pool.name)

        val coins =
            runBlocking {
                exposed.transaction {
                    SchemaUtils.create(Players)
                    Players.insert {
                        it[name] = "alice"
                        it[Players.coins] = 42
                    }
                }
                exposed.transaction {
                    Players.selectAll().where { Players.name eq "alice" }.single()[Players.coins]
                }
            }
        assertEquals(42, coins)
        assertEquals(listOf(connection.pool), ctx.extension(Database::class.java).openPools)
    }

    @Test
    fun `unload closes the pool and unregisters the database`() {
        val exposed = load().extension(ExposedDatabase::class.java)
        val connection = exposed.connect(DatabaseSettings("jdbc:h2:mem:exposed2;DB_CLOSE_DELAY=-1"))
        runBlocking { connection.transaction { SchemaUtils.create(Players) } }

        harness.unload("economy")

        assertTrue(connection.isClosed)
        assertTrue(connection.pool.isClosed)
        assertNotSame(connection.database, TransactionManager.primaryDatabase)
        assertFailsWith<IllegalStateException> { connection.transactionBlocking { } }
    }
}
