# Official extensions

**English** | [日本語](../ja/extensions.md)

An extension is a reusable library that is bound to one module. You add it as a normal Gradle dependency, and it is bundled into the module's JAR:

```kotlin
dependencies {
    implementation("io.github.kagemorikosame.craftkit:extension-config:0.5.1")
    implementation("io.github.kagemorikosame.craftkit:extension-gui:0.5.1")
    implementation("io.github.kagemorikosame.craftkit:extension-database:0.5.1")
    implementation("io.github.kagemorikosame.craftkit:extension-database-exposed:0.5.1")
    implementation("io.github.kagemorikosame.craftkit:extension-permissions:0.5.1")
}
```

In code, ask for an extension with `extension<T>()` (Java: `context.extension(T.class)`). Each module gets its own instance. The instance is closed when the module stops, which means listeners, open menus, connection pools and registered permissions are all released on a hot reload.

## Config: `extension-config`

```kotlin
@Serializable
data class Settings(val greeting: String = "Hello", @SerialName("max-homes") val maxHomes: Int = 3)

val config = extension<ConfigExtension>()
val settings: Settings = config.typed()                 // config.yml -> data class (kotlinx.serialization)
val messages = config.yaml("messages.yml")              // ConfigFile wrapping YamlConfiguration
messages.getString("welcome", "<green>Welcome!")
messages.set("last-start", System.currentTimeMillis()); messages.save()
messages.reload()
```

- If the module JAR contains the file (`src/main/resources/config.yml`), it is copied to the data folder on first use. The bundled copy also supplies defaults for keys that are missing from the file.
- Typed decoding converts the YAML tree to JSON and decodes it with `ignoreUnknownKeys = true`. The CraftKit Gradle plugin already applies the serialization compiler plugin.

## GUI: `extension-gui`

```kotlin
val gui = extension<Gui>()
val shop = gui.menu("<gold>Shop", rows = 3) {
    border(item(Material.GRAY_STAINED_GLASS_PANE) { name(" ") })
    slot(13, item(Material.DIAMOND) { name("<aqua>Diamond"); lore("<gray>100 coins"); glow() }) { click ->
        click.player.sendMessage(mm("<green>Bought (${click.clickType})"))
        click.close()
    }
    onClose { player -> }
}
command("shop") { shop.open(player) }
```

- Inside a menu, every click and drag is cancelled. Items cannot be taken out.
- `slot(row, column, item)`, `fill(item)`, `border(item)`. `fill` and `border` only fill empty slots.
- When the module stops or reloads, every menu of this module that is still open gets closed.
- `item(material) { name(); lore(); amount = n; glow(); flags(...); meta { } }` takes MiniMessage text, and the text is not italic unless you say so.

## Database: `extension-database`

```kotlin
val db = extension<Database>()
val pool = db.connect(db.sqlite("data.db"))            // or db.h2("data"), db.fromConfig(section),
                                                       // or DatabaseSettings(jdbcUrl, user, password)
launch {
    val coins = pool.query { conn ->                    // runs on Dispatchers.IO
        conn.prepareStatement("SELECT coins FROM players WHERE uuid = ?").use { st ->
            st.setString(1, player.uniqueId.toString())
            st.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }
    }
    player.sendMessage("Coins: $coins")                 // back on the server thread
}
pool.transaction { conn -> }                            // commit, or roll back on exception
pool.withConnection { conn -> }                         // blocking; warns when used on the main thread
```

- It uses HikariCP. The pool name is `craftkit-<moduleId>`. The pool is closed with the module.
- **No JDBC driver is bundled.** Paper already ships drivers for SQLite and MySQL. For anything else, add the driver as an `implementation` dependency.
- `fromConfig` reads these keys: `url` (or `jdbc-url`), `username`, `password`, `pool-size`, `driver`, `properties`. It also accepts `type: sqlite|h2` together with `file:`.

## Exposed: `extension-database-exposed`

```kotlin
object Players : Table("players") {
    val uuid = varchar("uuid", 36); val coins = integer("coins").default(0)
    override val primaryKey = PrimaryKey(uuid)
}

val exposed = extension<ExposedDatabase>()
exposed.connect(extension<Database>().sqlite("data.db"))
launch {
    exposed.transaction { SchemaUtils.create(Players) }
    val top = exposed.transaction { Players.selectAll().orderBy(Players.coins, SortOrder.DESC).limit(10).toList() }
}
```

It uses Exposed 1.x (`org.jetbrains.exposed.v1.*`). The database is unregistered from Exposed's `TransactionManager` when the module stops.

## Permissions: `extension-permissions`

```kotlin
val perms = extension<Permissions>()
perms.register("shop.use", "Open the shop", PermissionDefault.TRUE)
perms.register("shop.admin", "Manage the shop", PermissionDefault.OP, mapOf("shop.use" to true))

command("shop") {
    if (!perms.has(player, "shop.use")) fail("No permission")
    if (perms.inGroup(player, "vip")) reply("<gold>VIP discount applied")
}
```

- Permissions are added to the `PluginManager` and removed again when the module stops.
- `inGroup` uses the **LuckPerms** API when the LuckPerms plugin is enabled. Otherwise it checks the `group.<name>` permission. Your module does not need LuckPerms on its classpath. This is the reference example of an *external plugin adapter*.

## Writing your own extension

Third-party extensions use exactly the same SPI as the official ones:

```kotlin
class Holograms internal constructor(private val ctx: ExtensionContext) : Extension {
    fun spawn(location: Location, text: String): TextDisplay {
        val entity = location.world.spawn(location, TextDisplay::class.java) { it.text(mm(text)) }
        ctx.resources().onClose { entity.remove() }    // removed on module stop / reload
        return entity
    }
}

class HologramsFactory : ExtensionFactory<Holograms> {
    override fun type() = Holograms::class.java
    override fun create(context: ExtensionContext) = Holograms(context)
}
```

Register the factory in `src/main/resources/META-INF/services/craftkit.api.extension.ExtensionFactory`:

```txt
com.example.holograms.HologramsFactory
```

Rules:

- Depend on `io.github.kagemorikosame.craftkit:api` (and optionally `sdk`) as `api`/`implementation`. Depend on Paper as `compileOnly`.
- Register everything through `ExtensionContext.module()` (events, scheduler, ...) or `ExtensionContext.resources()`. Avoid static mutable state.
- An extension can use other extensions: `context.module().extension(Database::class.java)`.
