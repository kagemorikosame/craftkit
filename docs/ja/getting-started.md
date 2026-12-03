# はじめに

[English](../en/getting-started.md) | **日本語**

このチュートリアルでは、小さなプラグインを一から作り、ホットリロードを試し、通常の Paper プラグイン JAR としてパッケージします。

## 1. インストール

[README のインストール手順](../../README.ja.md#インストール手順)に従ってください。完了すると、次のコマンドが使えるようになります。

```sh
craftkit --version
craftkit doctor
```

## 2. ワークスペースを作る

```sh
craftkit new my-server --package com.example
cd my-server
```

> ヒント: インストーラーを使うと、手順 1 と 2 を 1 行で実行できます。
> 例: `curl -fsSL .../install.sh | sh -s -- new my-server --package com.example`
> 詳しくは [1 行でインストールとワークスペース作成](../../README.ja.md#1-行でインストールとワークスペース作成) を見てください。

| オプション | デフォルト | 意味 |
| --- | --- | --- |
| `--package` | `com.example` | ベースパッケージ。モジュール `economy` は `com.example.economy` になります |
| `--module` | `hello` | 最初に作るモジュール（作らない場合は `--no-module`） |
| `--lang` | `kotlin` | 最初のモジュールの言語: `kotlin` または `java` |
| `--accept-eula` | 確認あり | 開発サーバー用に [Minecraft EULA](https://aka.ms/MinecraftEULA) に同意します |

## 3. 開発サーバーを起動する

```sh
craftkit dev        # ./gradlew craftDev と同じ
```

`craftDev` は次の 3 つを行います。

1. すべてのモジュールをビルドし、`server/plugins/CraftKit/modules/` にコピーします。
2. ソースを監視する 2 つ目の Gradle プロセス `craftDeployAll --continuous` を起動します。
3. **CraftKit-DevHost** を入れた Paper 26.3 を起動します。コンソールはそのまま操作できます。

Minecraft 26.3 で `localhost:25565` に接続してください。サーバーはデフォルトでオンラインモードで動きます。`server/server.properties` はいつもどおり編集できます。

## 4. 編集してホットリロードする

`projects/hello/src/main/kotlin/com/example/hello/HelloModule.kt` を開き、参加時のメッセージを変更します。

```kotlin
event<PlayerJoinEvent> {
    joins++
    player.sendRich("<rainbow>Hot reloaded! <gray>(join #$joins)")
}
```

ファイルを保存すると、コンソールに次のように表示されます。

```txt
[CraftKit] Reloaded module 'hello' v1.0.0 (generation #2) in 48ms
```

入り直すと新しいメッセージが表示されます。`joins` カウンターは `state.int("joins")` で保存しているので、値が引き継がれています。

コードがコンパイルできない場合は Gradle がエラーを表示し、実行中のバージョンがそのまま動き続けます。新しいバージョンが `onEnable` で例外を投げた場合は、DevHost が 1 つ前の世代に戻します（ロールバック）。

## 5. モジュールを追加する

```sh
craftkit create economy
craftkit create admin-tools --lang java
```

新しいモジュールは自動で認識されます。settings プラグインがすべての `projects/*/craftkit.yml` を取り込むためです。ファイル監視に新しいプロジェクトを認識させるため、`craftkit dev` を一度だけ再起動してください。

## 6. テスト

```sh
craftkit test            # すべてのモジュール
craftkit test economy    # 1 つのモジュールだけ
```

テストは `ModuleTestHarness` を通じて [MockBukkit](https://github.com/MockBukkit/MockBukkit) 上で実行されます。このハーネスではホットリロードのシミュレーションもできます。詳しくは [guide.md#テスト](guide.md#テスト) を見てください。

## 7. 品質チェック

```sh
craftkit format     # 自動整形 (Spotless + ktlint / google-java-format)
craftkit lint       # detekt (Java の場合は Checkstyle / SpotBugs も)
craftkit check      # Lint + フォーマット確認 + テスト
```

これらは各モジュールの `craftkit.yml`（`quality:` セクション）で有効・無効を切り替えます。デフォルトではすべて実行され、どれか 1 つでも失敗すると `craftkit build` は JAR を出力しません。

## 8. プラグイン JAR をビルドする

```sh
craftkit build
ls dist/      # Hello.jar  Economy.jar  AdminTools.jar
```

どの JAR も普通の Paper プラグインです。CraftKit のランタイムと Kotlin は、パッケージ名を変えて（リロケーションして）JAR の中に同梱されています。JAR は任意の Paper 26.3 サーバーにコピーするだけで使え、そのサーバーに CraftKit は必要ありません。

DevHost なしで JAR が動くことを確認するには、次のコマンドを実行します。

```sh
craftkit smoke      # dist/*.jar を入れた実際の Paper サーバーを起動し、各プラグインが有効になるか確認
```

## 9. CI

`.github/workflows/ci.yml` は自動で生成されます。push のたびに次の処理を行います。

1. 使っているバージョンに対応するタグから CraftKit をインストールします。
2. `craftCheckAll` を実行します。
3. `craftBuildAll` を実行します。
4. `craftSmokeTest` を実行します。このステップでは `-PcraftkitAcceptEula=true` を渡しており、CI サーバー用に Minecraft EULA に同意します。それを望まない場合は、このステップを削除してください。
5. プラグイン JAR を成果物（artifacts）としてアップロードします。

## 次のステップ

- [ガイド](guide.md): DSL リファレンス、Java API、`craftkit.yml`、モジュール間のサービス連携、状態、テスト
- [公式拡張機能](extensions.md): 設定、GUI、データベース、権限
- [アーキテクチャ](architecture.md): ホットリロードの仕組みと注意点
