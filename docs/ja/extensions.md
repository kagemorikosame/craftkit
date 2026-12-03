# 公式拡張機能

[English](../en/extensions.md) | **日本語**

拡張機能は、1 つのモジュールに結び付けて使う再利用可能なライブラリです。通常の Gradle 依存関係として追加すると、モジュールの JAR に同梱されます。

```kotlin
dependencies {
    implementation("io.github.kagemorikosame.craftkit:extension-config:0.5.0")
    implementation("io.github.kagemorikosame.craftkit:extension-gui:0.5.0")
    implementation("io.github.kagemorikosame.craftkit:extension-database:0.5.0")
    implementation("io.github.kagemorikosame.craftkit:extension-database-exposed:0.5.0")
    implementation("io.github.kagemorikosame.craftkit:extension-permissions:0.5.0")
}
```

コードでは `extension<T>()`（Java では `context.extension(T.class)`）で拡張機能を取得します。インスタンスはモジュールごとに作られ、モジュールの停止時に閉じられます。そのため、リスナー・開いているメニュー・コネクションプール・登録した権限は、ホットリロード時にすべて解放されます。

## 設定: `extension-config`

```kotlin
@Serializable
data class Settings(val greeting: String = "Hello", @SerialName("max-homes") val maxHomes: Int = 3)

val config = extension<ConfigExtension>()
val settings: Settings = config.typed()                 // config.yml -> データクラス (kotlinx.serialization)
val messages = config.yaml("messages.yml")              // YamlConfiguration をラップした ConfigFile
messages.getString("welcome", "<green>Welcome!")
messages.set("last-start", System.currentTimeMillis()); messages.save()
messages.reload()
```

- モジュール JAR にファイル（`src/main/resources/config.yml`）が含まれている場合、初回使用時にデータフォルダーへコピーされます。同梱されたファイルは、ファイルに足りないキーのデフォルト値としても使われます。
- 型付きのデコードでは、YAML のツリーを JSON に変換し、`ignoreUnknownKeys = true` でデコードします。serialization コンパイラープラグインは、CraftKit の Gradle プラグインがすでに適用しています。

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

- メニュー内では、すべてのクリックとドラッグがキャンセルされます。アイテムを取り出すことはできません。
- `slot(row, column, item)`、`fill(item)`、`border(item)`。`fill` と `border` は空いているスロットだけを埋めます。
- モジュールが停止またはリロードすると、そのモジュールのメニューで開いたままのものはすべて閉じられます。
- `item(material) { name(); lore(); amount = n; glow(); flags(...); meta { } }` は MiniMessage のテキストを受け取ります。テキストは、指定しない限り斜体になりません。

## データベース: `extension-database`

```kotlin
val db = extension<Database>()
val pool = db.connect(db.sqlite("data.db"))            // db.h2("data")、db.fromConfig(section)、
                                                       // DatabaseSettings(jdbcUrl, user, password) も可
launch {
    val coins = pool.query { conn ->                    // Dispatchers.IO で実行
        conn.prepareStatement("SELECT coins FROM players WHERE uuid = ?").use { st ->
            st.setString(1, player.uniqueId.toString())
            st.executeQuery().use { rs -> if (rs.next()) rs.getInt(1) else 0 }
        }
    }
    player.sendMessage("Coins: $coins")                 // サーバースレッドに戻っている
}
pool.transaction { conn -> }                            // コミット。例外時はロールバック
pool.withConnection { conn -> }                         // ブロッキング。メインスレッドで使うと警告
```

- HikariCP を使います。プール名は `craftkit-<moduleId>` です。プールはモジュールと一緒に閉じられます。
- **JDBC ドライバーは同梱していません。** Paper には SQLite と MySQL のドライバーがもともと入っています。それ以外を使う場合は、ドライバーを `implementation` 依存関係として追加してください。
- `fromConfig` は次のキーを読みます: `url`（または `jdbc-url`）、`username`、`password`、`pool-size`、`driver`、`properties`。`type: sqlite|h2` と `file:` の組み合わせにも対応しています。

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

Exposed 1.x（`org.jetbrains.exposed.v1.*`）を使います。モジュールの停止時に、データベースは Exposed の `TransactionManager` から登録解除されます。

## 権限: `extension-permissions`

```kotlin
val perms = extension<Permissions>()
perms.register("shop.use", "Open the shop", PermissionDefault.TRUE)
perms.register("shop.admin", "Manage the shop", PermissionDefault.OP, mapOf("shop.use" to true))

command("shop") {
    if (!perms.has(player, "shop.use")) fail("No permission")
    if (perms.inGroup(player, "vip")) reply("<gold>VIP discount applied")
}
```

- 権限は `PluginManager` に追加され、モジュールの停止時に再び削除されます。
- `inGroup` は、LuckPerms プラグインが有効なときは **LuckPerms** の API を使います。そうでない場合は `group.<name>` 権限を確認します。モジュールのクラスパスに LuckPerms を入れる必要はありません。これは*外部プラグインアダプター*の参考実装です。

## 独自の拡張機能を作る

サードパーティの拡張機能も、公式のものとまったく同じ SPI を使います。

```kotlin
class Holograms internal constructor(private val ctx: ExtensionContext) : Extension {
    fun spawn(location: Location, text: String): TextDisplay {
        val entity = location.world.spawn(location, TextDisplay::class.java) { it.text(mm(text)) }
        ctx.resources().onClose { entity.remove() }    // モジュールの停止・リロード時に削除
        return entity
    }
}

class HologramsFactory : ExtensionFactory<Holograms> {
    override fun type() = Holograms::class.java
    override fun create(context: ExtensionContext) = Holograms(context)
}
```

ファクトリーは `src/main/resources/META-INF/services/craftkit.api.extension.ExtensionFactory` に登録します。

```txt
com.example.holograms.HologramsFactory
```

ルール:

- `io.github.kagemorikosame.craftkit:api`（必要なら `sdk` も）には `api` / `implementation` で依存します。Paper には `compileOnly` で依存します。
- 登録はすべて `ExtensionContext.module()`（イベント、スケジューラーなど）か `ExtensionContext.resources()` を通じて行います。変更可能な static 状態は避けてください。
- 拡張機能から他の拡張機能を使うこともできます: `context.module().extension(Database::class.java)`。
