# アーキテクチャとホットリロード

[English](../en/architecture.md) | **日本語**

## 目標

1. コードを変更したら、**サーバーを再起動せずに**結果を確認できること。リロードされるのは変更したモジュールだけです。
2. **同じゲームロジック**を、CraftKit に依存しない通常の Paper プラグイン JAR として配布できること。
3. 品質チェック（Lint、フォーマット、テスト、CI）を標準で有効にすること。
4. フレームワークを改造しなくても、公開 API と SPI を通じて CraftKit を拡張できること。

CraftKit には独自の言語やインタープリターはありません。モジュールは普通の Kotlin / Java で書き、Gradle を通じて通常の Kotlin/JVM コンパイラーでコンパイルします。

## 構成要素

```txt
CraftKit API (craftkit.api, Java)        stable contracts: Module, ModuleContext, Events, Commands,
  │                                      Scheduler, Services, StateStore, ResourceScope, Extension SPI
  ├── Runtime (craftkit.runtime)         shared implementation used by every host
  ├── Kotlin SDK (craftkit.sdk)          DSL on top of the API
  ├── Extensions (craftkit.extension.*)  official libraries using the public SPI
  │
  ├── DevHost (craftkit.devhost)         Paper plugin, development only
  ├── Standalone (craftkit.standalone)   JavaPlugin bootstrap inside each distributable JAR
  └── Testing (craftkit.testing)         MockBukkit host for unit tests
```

3 つのホスト（DevHost、単体 JAR、テスト）は、どれも同じ `ModuleInstance` のライフサイクルで動きます。違うのは小さな `ModuleHost` インターフェースの部分だけです。具体的には、使うサービスレジストリ、コマンドの橋渡し方法、データフォルダーの場所、ログ名が異なります。

## 開発モード

```txt
Gradle (craftDeployAll --continuous)
   │  incremental compile → craftDevJar → atomic copy
   ▼
server/plugins/CraftKit/modules/economy.jar      ← watched by DevHost (WatchService, debounced)
   │  SHA-256 changed?
   ▼
copy to .generations/economy-<n>.jar             ← the source JAR is never locked (Windows friendly)
   ▼
ModuleClassLoader(economy, gen n)
   parent:  DevHost  (JDK, Kotlin, CraftKit API/SDK/runtime, Paper, Adventure ... shared)
   own:     the module JAR (child first)
   deps:    class loaders of required/optional modules (service contracts)
```

### リロードの流れ

1. **準備。** 変更されたモジュールと、それに依存するすべてのモジュールについて、新しい JAR を新しい世代用の JAR としてコピーし、新しいクラスローダーを作ります。依存するモジュールも対象になるのは、新しい契約クラスとリンクし直す必要があるためです。
2. **事前検証。** main クラスを読み込んで確認します。ここで失敗した場合、実行中の世代には**一切手を触れません**。
3. 古い世代を**停止**します。依存する側から先に止めます。`onDisable` が実行され、`ResourceScope` が閉じられ、状態が JSON として保存されます。
4. 新しい世代を、復元した状態とともに**起動**します。依存される側から先に起動します。
5. 有効化に失敗した場合は**ロールバック**します。起動済みのものを停止し、まだ閉じていないクラスローダーから 1 つ前の世代を再起動します。
6. **確定。** 古いクラスローダーを閉じ、リーク検出（`/craftkit leaks`）に引き渡します。

### 解放されるもの

| リソース | リロード時の動作 |
| --- | --- |
| イベントリスナー | 登録 1 件ごとに Bukkit の `Listener` を 1 つ作り、個別に登録解除 |
| コマンド | 名前ごとに固定の `RouterCommand` を使い、ハンドラーだけを差し替え |
| タスク | キャンセル。実行中の非同期タスクは最大 3 秒待機 |
| コルーチン | モジュールの `CoroutineScope` をキャンセル |
| サービス | 登録解除。リスナーに通知し、依存するモジュールをリロード |
| 拡張機能 | 閉じる（メニューを閉じ、プールを閉じ、権限を削除） |
| 状態 | JSON 互換の値だけを次の世代に引き継ぎ |
| クラスローダー | 閉じる。リーク検出のため弱参照で追跡 |

自動テストと実際の Paper 1.21.11 での動作により、次のことを確認済みです。

- 100 回連続でリロードしても、リスナーとタスクはちょうど 1 つずつしか残りません。使われなくなったクラスローダーはすべてガベージコレクションされます。
- `onEnable` が失敗すると、1 つ前の世代にロールバックされます。
- 提供側をリロードすると、依存するモジュールが正しい順序でリロードされます。
- 正常に停止したあと、Windows でも世代ごとの JAR が削除されます。

### 既知の制限

- ホットリロードは**開発用サーバー**のための機能です。本番環境での無停止アップデートには対応していません。
- Paper API に直接登録したものは自動で追跡できません。`context.resources()` を使ってください。
- クラスローダーの分離は**サンドボックスではありません**。モジュールは信頼できるコードとして扱われます。
- データベースへの書き込みなど、サーバー外への副作用は、リロードが失敗してもロールバックされません。
- サービスの契約を変更すると、それに依存するモジュールもリロードされます。依存するモジュールがコンパイルできなくなった場合は Gradle が報告し、実行中のバージョンがそのまま使われます。

## スタンドアロンモード

`craftBuild` は shadow JAR を作成します。

```txt
Economy.jar
├── plugin.yml       main: com.example.economy.shaded.craftkit.standalone.CraftKitBootstrapPlugin
├── craftkit.yml
├── config.yml …     your resources
├── com/example/economy/**                  your classes
└── com/example/economy/shaded/
    ├── craftkit/{api,runtime,sdk,standalone,extension}/**
    └── kotlin/**, kotlinx/**               relocated runtime libraries
```

- Paper API は `compileOnly` です。DevHost、コンパイラー、ファイル監視は含まれません。
- リロケーションによって CraftKit と Kotlin は各プラグインの中に閉じるので、1 つのサーバーで多数の CraftKit プラグインを動かせます。`craftSmokeTest` は実サーバーでこれを確認します。
- `META-INF/services` のファイルはマージされたうえでリロケーションされるため、`ServiceLoader` で拡張機能が見つかります。
- サービスは Bukkit の `ServicesManager` を経由します。モジュールの依存関係は `plugin.yml` の `depend` / `softdepend` になります。

## 品質パイプライン

| ステップ | 開発（保存 / リロード） | ビルド（`craftBuild`） | CI |
| --- | --- | --- | --- |
| コンパイル / 型チェック | ✔ | ✔ | ✔ |
| Lint（detekt、Checkstyle、SpotBugs） | 任意（`run-on-save`） | ✔（`fail-on-build`） | ✔ |
| フォーマット確認（Spotless） | – | ✔（`check-on-build`） | ✔ |
| 自動整形 | 明示的に実行（`craftkit format`）または `auto-format-on-save` | – | – |
| 単体テスト（JUnit + MockBukkit） | 任意 | ✔（`run-on-build`） | ✔ |
| 実 Paper サーバーでのスモークテスト | – | `craftkit smoke` | ✔ |

品質チェックのステップが 1 つでも失敗すると、`dist/` に JAR は出力されません。

## ロードマップ

- Maven Central と Gradle Plugin Portal に公開し、ローカルインストールを不要にする。
- Minecraft 向けの Lint ルール: 非同期コードからの Paper API 呼び出し、メインスレッドでのブロッキングなデータベース呼び出し、管理されていないリスナー / スレッド、古いクラスローダーへの参照。
- Folia への対応と、連携アダプターの追加（Vault、PlaceholderAPI、WorldGuard）。
- 拡張機能そのものの動的インストールとホットリロード。
