# ガイド

[English](../en/guide.md) | **日本語**

- [モジュール](#モジュール)
- [craftkit.yml](#craftkityml)
- [Kotlin DSL リファレンス](#kotlin-dsl-リファレンス)
- [Java API](#java-api)
- [リロード後も残る状態](#リロード後も残る状態)
- [モジュール間のサービス連携](#モジュール間のサービス連携)
- [自分で管理するリソース](#自分で管理するリソース)
- [テスト](#テスト)
- [Gradle の設定](#gradle-の設定)

## モジュール

**モジュール**は 1 つの機能のまとまりで、配布時には 1 つのプラグインになります。エントリーポイントは `craftkit.api.Module` を実装します。

```java
public interface Module {
  void enable(ModuleContext context) throws Exception;
  default void disable(ModuleContext context) throws Exception {}
}
```

Kotlin では、通常は代わりに `craftkit.sdk.CraftModule` を継承します。クラスには引数なしの public コンストラクターが必要です。Kotlin の `object` でも構いません。

定義ブロックは、ホットリロードのたびを含め、**モジュールが有効になるたびに毎回**実行されます。コンテキストや DSL を通じて登録したものは、モジュールが無効になるとすべて解放されます。モジュールのオブジェクトを static フィールドや他のプラグインに保持しないでください。

## craftkit.yml

各モジュールのディレクトリには `craftkit.yml` があります。

```yaml
id: economy                 # 一意・小文字: [a-z0-9][a-z0-9_-]*
name: Economy               # 配布用 JAR でのプラグイン名 (デフォルト: id)
version: 1.0.0              # デフォルト: Gradle プロジェクトのバージョン
main: com.example.economy.EconomyModule
api-version: "1.21"
description: Simple economy
authors: [you]
website: https://example.com

dependencies:
  required: [Vault]         # Paper プラグイン -> plugin.yml の depend
  optional: [LuckPerms]     # Paper プラグイン -> plugin.yml の softdepend
  modules:                  # 同じワークスペース内の他の CraftKit モジュール
    required: [core]        #   -> compileOnly 依存 + depend
    optional: [quests]      #   -> compileOnly 依存 + softdepend
  # 省略形: `modules: [core]` は required と同じ

development:
  hot-reload: true          # false: DevHost は /craftkit reload <id> のときだけリロード
  preserve-state: true      # リロードをまたいで context.state() を保持

quality:
  lint:
    enabled: true           # detekt (Java の場合は Checkstyle / SpotBugs も)
    run-on-save: false      # 開発時の配置のたびに Lint も実行
    fail-on-build: true     # Lint の失敗で craftBuild を止める
  format:
    enabled: true           # Spotless
    auto-format-on-save: false
    check-on-build: true
  test:
    enabled: true
    run-on-build: true

build:
  standalone: true          # false: 配布用 JAR を作らない (開発専用モジュール)
```

このファイルは Gradle プラグインが読み込みます。正規化した `craftkit.yml` と `plugin.yml` を生成し、依存関係と品質チェック用のタスクを設定します。

## Kotlin DSL リファレンス

```kotlin
import craftkit.sdk.*

class ShopModule : CraftModule({
    // ----- プロパティ
    id; logger; server; plugin; mode; isDevelopment; dataFolder; state; services; scheduler; context

    // ----- ライフサイクル
    onEnable { }                    // 定義ブロックの実行後
    onDisable { }                   // リソースが解放される前
    onClose { }                     // 低レベル: スコープが閉じるときに実行
    myThread.closeWithModule()      // 任意の AutoCloseable

    // ----- イベント (レシーバー = イベント)
    event<PlayerJoinEvent> { player.sendRich("<green>Hi") }
    event<BlockBreakEvent>(priority = EventPriority.HIGH, ignoreCancelled = true) { isCancelled = true }

    // ----- コマンド
    command("hello", "hi", description = "Greets", permission = "shop.hello",
        tabComplete = { Completions.onlinePlayers() }) {
        val target = arg(0) ?: sender.name       // 他に requireArg, intArg, doubleArg, playerArg
        reply("<gold>Hello $target")             // MiniMessage
        if (!isPlayer) fail("Players only")      // 赤字のエラーを表示してコマンドを中断
    }
    commandGroup("shopadmin", permission = "shop.admin") {
        sub("reload", description = "Reload prices") { reply("ok") }
        sub("give", usage = "<player> <item>", tabComplete = { Completions.onlinePlayers() }) {
            val p = playerArg(0)
        }
        default { reply("<red>Unknown sub command") }  // 省略可。省略時はヘルプ一覧を自動生成
    }

    // ----- タスク
    repeatTask(period = 20.ticks) { }                // period = 5.seconds (kotlin.time) も可
    repeatTask(period = 5.seconds, async = true) { }
    delayedTask(40.ticks) { }
    asyncTask { }

    // ----- コルーチン (モジュール停止時にキャンセル)
    launch {
        val data = offMainThread { http.get(url) }   // Dispatchers.IO
        player.sendMessage(data)                     // サーバースレッドに戻っている
        waitTicks(20.ticks)
    }

    // ----- サービス
    provide<EconomyService>(MyEconomy())
    val economy = service<EconomyService>()          // ServiceRef: 使うたびに解決し直す
    watchService<EconomyService> { impl -> logger.info("economy now $impl") }

    // ----- 拡張機能とテキスト
    val gui = extension<Gui>()
    text("<red>MiniMessage")                         // -> Component
    broadcast("<yellow>Server message")
})
```

補足:

- コマンドは、ホストが管理する固定の入口に登録されます。ホットリロードでは処理部分（ハンドラー）だけを差し替えるので、プレイヤーのタブ補完はそのまま使えます。フォールバックのプレフィックスは、開発中は `craftkit:`、単体 JAR では小文字のプラグイン名です。
- ハンドラーが投げた例外は、モジュール ID 付きでログに出力されます。プレイヤーには汎用的なメッセージが表示されます。`CommandFailure`（`fail("...")`）はそのまま送信者に表示されます。
- 非同期のコードから Paper API を呼ぶのは安全ではありません。`onMainThread { }`、`scheduler.callSync { }`、または `launch { }` のコルーチンでメインスレッドに戻してください。コルーチンは、`offMainThread` を使わない限りメインスレッドで動きます。

## Java API

DSL でできることは、すべて Java からも `ModuleContext` を通じて使えます。

```java
public final class HelloModule implements Module {
  @Override
  public void enable(ModuleContext ctx) {
    ctx.events().listen(PlayerJoinEvent.class, e -> e.getPlayer().sendMessage("Hi"));

    ctx.commands().register(
        CommandSpec.builder("hello", inv -> inv.sender().sendMessage("Hello!"))
            .aliases("hi").permission("hello.use").description("Greets")
            .completer(inv -> List.of("a", "b"))
            .build());

    ctx.scheduler().runTimer(0, 20, () -> ctx.logger().info("tick"));
    ctx.services().provide(GreetingService.class, new DefaultGreetingService());
    ServiceRef<EconomyService> economy = ctx.services().ref(EconomyService.class);

    Path config = ctx.saveDefaultResource("config.yml");
    ctx.resources().register(myExecutorAsAutoCloseable);
  }
}
```

| `ModuleContext` | 用途 |
| --- | --- |
| `description()`, `id()`, `mode()` | 解析済みの `craftkit.yml`、`DEVELOPMENT` / `STANDALONE` / `TEST` |
| `plugin()`, `server()`, `logger()` | ホストプラグイン（DevHost またはプラグイン自身）、サーバー、モジュール用ロガー |
| `dataFolder()` | 開発中は `plugins/CraftKit/data/<id>`、単体 JAR では `plugins/<Name>` |
| `events()`, `commands()`, `scheduler()` | 自動で解放される登録 |
| `services()`, `state()`, `resources()` | サービス、リロード後も残る状態、`ResourceScope` |
| `extension(type)`, `findExtension(type)` | 公式・サードパーティの拡張機能 |
| `resource(path)`, `saveDefaultResource(path)` | モジュール JAR に同梱されたファイル |

## リロード後も残る状態

`context.state()`（Kotlin では `state`）はキーと値のストアです。`preserve-state: true` のとき、DevHost はこれをモジュールの次の世代に引き継ぎ、サーバー停止時には `data/<id>/.craftkit-state.json` に保存します。

```kotlin
var visits by state.int("visits")          // long, double, boolean, string のデリゲートもある
state.put("balances", mapOf(uuid.toString() to 12.5))
val balances = state.getMap("balances")
```

保存できるのは JSON 互換の値だけです: `String`、数値、`Boolean`、`UUID`、enum、`List`、文字列キーの `Map`。モジュールのオブジェクトを保存すると古いクラスローダーが解放されなくなるため、ストアはそのような値を `IllegalArgumentException` で拒否します。

よくあるパターンは、モジュールの有効化時に `state` からメモリ上のオブジェクトを組み立て直し、`onDisable` で（必要なら定期的にも）書き戻す方法です。

単体 JAR では、このストアはメモリ上にしかありません。サーバーの再起動後も残す必要があるデータには、ファイルやデータベースを使ってください。

## モジュール間のサービス連携

1. 提供する側のモジュールは、契約となるインターフェースを宣言し、実装を提供します。

   ```kotlin
   // projects/economy: com.example.economy.api.EconomyService
   provide<EconomyService>(Balances())
   ```

2. 利用する側のモジュールは、`craftkit.yml` で依存関係を宣言します。

   ```yaml
   dependencies:
     modules:
       required: [economy]
   ```

   Gradle プラグインが `compileOnly(project(":projects:economy"))` を追加します。契約のクラスが二重に同梱されることは**ありません**。実行時には提供側のものが使われます。

3. `ServiceRef` を使ってください。実装オブジェクトを保持してはいけません。

   ```kotlin
   val economy = service<EconomyService>()
   command("buy") { economy.get().withdraw(player.uniqueId, 10.0) }
   ```

| | 開発中（DevHost） | 単体 JAR |
| --- | --- | --- |
| レジストリ | DevHost のサービスレジストリ | Bukkit の `ServicesManager` |
| クラスの共有 | 依存する側のクラスローダーが提供側のクラスローダーに委譲 | Paper のプラグインクラスローダー（plugin.yml の `depend`） |
| 提供側のリロード | 依存するモジュールも依存順にリロード | 通常のプラグイン再起動 |

ヒント: 契約は小さく保ち、専用のパッケージ（`...api`）に置き、シグネチャには Java / JDK の型を使うのがおすすめです。Kotlin の標準ライブラリは配布用 JAR ごとに別々にリロケーションされるため、Kotlin 専用の型（関数型や `suspend`）を使ったシグネチャは 2 つのプラグインの間で共有できません。

## 自分で管理するリソース

Paper API を直接使ったもの（独自のスレッド、`Bukkit.getPluginManager().registerEvents`、ソケットなど）は CraftKit から見えません。後片付けの処理を登録してください。

```kotlin
val executor = Executors.newSingleThreadExecutor()
onClose { executor.shutdownNow() }
// または: context.resources().register(AutoCloseable { executor.shutdownNow() })
```

モジュールのクラスへの参照を、他のプラグイン、共有ライブラリの static フィールド、`ThreadLocal` に保持しないでください。古い世代がガベージコレクションされたかどうかは、あとから `/craftkit leaks` で確認できます。

## テスト

`craftkit-testing` は、すべてのモジュールのテスト用クラスパスに追加されます。

```kotlin
class EconomyModuleTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest fun setUp() { harness = ModuleTestHarness.start() }   // MockBukkit サーバー
    @AfterTest fun tearDown() = harness.close()

    @Test
    fun `balances survive a hot reload`() {
        val ctx = harness.load(EconomyModule())          // テスト用クラスパスから craftkit.yml を読む
        val alice = harness.player("alice")
        harness.command(alice, "pay bob 10")
        harness.tick(20)                                 // スケジューラーを進める
        val reloaded = harness.reload("economy")         // 無効化、状態の JSON 往復、有効化
        assertEquals(1, reloaded.state().getInt("joins", 0))
    }
}
```

`harness.load(description) { factory() }` を使うと、依存先のモジュールなど、`craftkit.yml` のないモジュールも読み込めます。`ModuleTestHarness.describe(module, id)` は最小限の description を作成します。

実サーバーで確認するには `craftkit smoke`（`craftSmokeTest`）を実行してください。

## Gradle の設定

```kotlin
// projects/<id>/build.gradle.kts
plugins { id("io.github.kagemorikosame.craftkit") }

craftkit {
    paperVersion.set("1.21.11-R0.1-SNAPSHOT")   // コンパイルに使う Paper API
    relocate("com.zaxxer.hikari")               // 単体 JAR で追加でリロケーションするパッケージ
    relocateKotlin.set(true)                    // kotlin/kotlinx をリロケーション (デフォルト)
    relocationPrefix.set("com.example.economy.shaded")   // デフォルト: <main パッケージ>.shaded
}

dependencies {
    implementation("io.github.kagemorikosame.craftkit:extension-gui:0.4.0")
    implementation("com.google.code.gson:gson:2.11.0")    // 両方の JAR に同梱
    compileOnly("net.luckperms:api:5.5")                  // 他のプラグインが提供
}
```

```kotlin
// build.gradle.kts (ルート)
craftkitWorkspace {
    minecraftVersion.set("1.21.11")
    acceptEula.set(true)
    jvmArgs.set(listOf("-Xmx4G"))
    watch.set(true)               // craftDev で継続ビルドを開始
}
```

Gradle プロパティ: `-PcraftkitAcceptEula=true`、`-PcraftkitNoWatch=true`、`-Pcraftkit.serverDir=<dir>`、`craftkit.autoInclude=false`（`gradle.properties` に書くと、`projects/*` の自動取り込みを無効にします）。
