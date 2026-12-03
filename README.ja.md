# CraftKit

[English](README.md) | **日本語**

[![CI](https://github.com/kagemorikosame/craftkit/actions/workflows/ci.yml/badge.svg)](https://github.com/kagemorikosame/craftkit/actions/workflows/ci.yml)
![Paper](https://img.shields.io/badge/Paper-26.3-blue)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5-purple)
![JDK](https://img.shields.io/badge/JDK-25-orange)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

> **Skript の手軽さ × Next.js の開発体験 × Paper プラグインの拡張性**

CraftKit は Minecraft **Paper** プラグインを作るための Kotlin フレームワークです。

- **サーバーを再起動せずに反映（ホットリロード）。** ファイルを保存すると、そのモジュールだけが再コンパイルされて差し替わります。多くの場合 100ms 以内です。
- **配布するのは通常のプラグイン JAR。** 同じコードから普通の Paper プラグインを作れます。導入するサーバー側に CraftKit は**不要**です。
- **品質チェックは最初から有効。** 新しく作るプロジェクトには Lint・フォーマット・テスト・CI があらかじめ設定されています。

```kotlin
class ExampleModule : CraftModule({
    onEnable { logger.info("読み込み完了！") }

    event<PlayerJoinEvent> { player.sendRich("<green>ようこそ！") }

    command("hello") { reply("<gold>こんにちは、${sender.name}さん！") }

    repeatTask(period = 20.ticks) { /* 1 秒ごと */ }

    onDisable { logger.info("終了しました") }
})
```

## 目次

- [特徴](#特徴)
- [仕組み](#仕組み)
- [インストール手順](#インストール手順)
- [クイックスタート](#クイックスタート)
- [コマンド一覧](#コマンド一覧)
- [プロジェクト構成](#プロジェクト構成)
- [ドキュメント](#ドキュメント)
- [CraftKit 自体の開発](#craftkit-自体の開発)
- [ライセンス](#ライセンス)

## 特徴

| | |
| --- | --- |
| ⚡ **モジュール単位のホットリロード** | モジュールごとに専用のクラスローダーを使います。リスナー・コマンド・タスク・コルーチン・サービスは CraftKit が記録しておき、リロード時に解放します。リロードに失敗したら元の状態に戻します。状態を引き継ぐこともできます。 |
| 📦 **単体で動く JAR を出力** | `craftkit build` で `dist/<Name>.jar` ができます。ランタイムはパッケージ名を変えて同梱されます。DevHost もコンパイラも要りません。 |
| 🧩 **Kotlin DSL と Java API** | 短く書ける `CraftModule({ ... })` を使うか、Java から扱いやすい `craftkit.api.Module` インターフェースを実装します。 |
| 🔌 **モジュール間のサービス連携** | あるモジュールが `EconomyService` を提供し、別のモジュールがそれを使えます。開発中は DevHost の仕組み、本番では Bukkit の `ServicesManager` で同じコードが動きます。 |
| 🧰 **公式拡張機能** | Config（YAML と、kotlinx.serialization で型付きの設定）、GUI メニュー、Database（HikariCP）、Exposed、Permissions（LuckPerms 連携付き） |
| ✅ **品質ゲート** | detekt、ktlint/Spotless、Java 用の Checkstyle/SpotBugs、JUnit と MockBukkit、実サーバーでのスモークテスト、GitHub Actions。どれも最初から有効です。 |
| 🛠 **CLI** | `craftkit new / create / dev / reload / lint / format / check / test / build / smoke` |

## 仕組み

```txt
          利用者の Kotlin / Java モジュール (projects/*)
                         |
             CraftKit Gradle プラグイン / CLI
                         |
               JVM バイトコード (.class)
                /                     \
       開発用モジュール JAR        配布用プラグイン JAR
             |                          |
       CraftKit-DevHost           Bootstrap JavaPlugin
       (モジュールごとに           (ランタイムを同梱し
        専用クラスローダー)          パッケージ名を変更)
             |                          |
        開発用 Paper 鯖              通常の Paper 鯖
        (ホットリロード)             (CraftKit 不要)
```

仕組みの詳細は [docs/ja/architecture.md](docs/ja/architecture.md) にあります。

## インストール手順

### 必要なもの

- **JDK 25 以上**（`java -version` で確認できます。[Temurin](https://adoptium.net/) がおすすめです）
- **Git**
- 初回ビルド時のインターネット接続（Gradle と Paper をダウンロードします）
- 開発サーバーは Paper **26.3** で、自動でダウンロードされます

Gradle をインストールする必要はありません。各プロジェクトに Gradle Wrapper が入っています。

> **Minecraft 1.21.11 を使い続ける場合**は CraftKit **0.4.x**（JDK 21・Paper 1.21.11）を使ってください。
> `CRAFTKIT_VERSION=v0.4.3 sh install.sh`（PowerShell では `$env:CRAFTKIT_VERSION = "v0.4.3"`）でインストールし、プラグインのバージョンは `0.4.3` を指定します。

### 1 行でインストールとワークスペース作成

`create-next-app` のように、1 つのコマンドで CraftKit のインストール（必要な場合のみ）と、今いるフォルダーへの新しいワークスペース作成をまとめて行えます。

```sh
# macOS / Linux
curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh -s -- new my-server --package com.example
```

```powershell
# Windows (PowerShell)
& ([scriptblock]::Create((irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1))) new my-server --package com.example
```

`new` 以降は [`craftkit new`](#コマンド一覧) にそのまま渡されます。`--module economy`、`--lang java`、`--accept-eula` なども指定できます。初回は CraftKit をビルドするため数分かかります。2 回目以降はインストール済みのバージョンを検出し、数秒でワークスペースを作ります。強制的に再ビルドしたい場合は `CRAFTKIT_FORCE=1` を付けてください。

以下は、同じことを 1 ステップずつ行う手順です。

### 1. CraftKit をインストールする

CraftKit はソースからインストールします。以下の手順で CraftKit をビルドし、**ローカル Maven リポジトリ**（`~/.m2`）に登録します。あわせて `craftkit` CLI も入ります。Maven Central と Gradle Plugin Portal での公開は今後の予定です。

**macOS / Linux**

```sh
curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh
export PATH="$HOME/.craftkit/cli/bin:$PATH"   # この行を ~/.bashrc や ~/.zshrc に追加してください
```

**Windows (PowerShell)**

```powershell
irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1 | iex
# PATH に追加するフォルダーが表示されます: %USERPROFILE%\.craftkit\cli\bin
```

**手動でインストールする場合**（スクリプトと同じ処理です）

```sh
git clone --branch v0.5.0 https://github.com/kagemorikosame/craftkit.git
cd craftkit
./gradlew publishToMavenLocal :cli:installDist      # Windows では gradlew.bat ...
# CLI は cli/build/install/craftkit/bin にできます。このフォルダーを PATH に追加してください。
```

インストールできたか確認します。

```sh
craftkit --version     # CraftKit 0.5.0 (Minecraft 26.3)
craftkit doctor        # Java とローカル Maven リポジトリを確認します
```

### 2. ワークスペースを作る

```sh
craftkit new my-server --package com.example
cd my-server
```

途中で [Minecraft EULA](https://aka.ms/MinecraftEULA) に同意するか聞かれます。開発サーバーを動かすには同意が必要です。あとから `build.gradle.kts` の `acceptEula.set(true)` で設定することもできます。

### 3. 開発を始める

```sh
craftkit dev
```

すべてのモジュールを配置し、CraftKit-DevHost を入れた Paper を起動します。同時に Gradle の継続ビルド（ファイル監視）も始まります。`projects/hello/src/main/kotlin/...` を編集して保存すると、`localhost:25565` に接続したままモジュールが再コンパイルされ、ホットリロードされます。

### CLI を使わない場合

`craftkit new` は使わなくても構いません。どの Gradle ビルドでも、次の 3 か所を書けば CraftKit を使えます。

`settings.gradle.kts`

```kotlin
pluginManagement {
    repositories { mavenLocal(); gradlePluginPortal(); mavenCentral() }
}
plugins {
    // projects/<dir> を自動で取り込み、リポジトリを設定します
    id("io.github.kagemorikosame.craftkit.settings") version "0.5.0"
}
```

`build.gradle.kts`（ルート）

```kotlin
plugins { id("io.github.kagemorikosame.craftkit.workspace") }
craftkitWorkspace { acceptEula.set(true) }   // https://aka.ms/MinecraftEULA を読んで同意してから
```

`projects/<id>/build.gradle.kts`（同じフォルダーに [`craftkit.yml`](docs/ja/guide.md#craftkityml) も置きます）

```kotlin
plugins { id("io.github.kagemorikosame.craftkit") }
```

## クイックスタート

```sh
craftkit create economy                  # projects/economy に Kotlin モジュールを作成
craftkit create admin-tools --lang java  # Java モジュールを作成
craftkit dev                             # 開発サーバー（ホットリロード）
craftkit check                           # Lint + フォーマット確認 + テスト
craftkit build                           # dist/Economy.jar と dist/AdminTools.jar を出力
```

`dist/` の JAR は、どの Paper 26.3 サーバーでも `plugins/` に入れるだけで動きます。

開発中は、ゲーム内やサーバーコンソールで `/craftkit`（別名 `/ck`）を使ってモジュールを管理できます。

```txt
/craftkit list               動いているモジュール・世代・エラー
/craftkit reload <id|all>    モジュールと、それに依存するモジュールをリロード
/craftkit info <id>          依存関係・登録中のタスク・状態などの詳細
/craftkit leaks              古いクラスローダーがメモリから解放されたか確認
/craftkit services | commands
```

## コマンド一覧

| CLI | Gradle | 内容 |
| --- | --- | --- |
| `craftkit new <name>` | – | 新しいワークスペース（Gradle Wrapper・CI・品質設定を含む） |
| `craftkit create <id> [--lang java]` | – | `projects/` に新しいモジュールを作成 |
| `craftkit dev` | `./gradlew craftDev` | 開発サーバーとファイル監視（ホットリロード） |
| `craftkit server` | `./gradlew craftServer` | ファイル監視なしで開発サーバーを起動 |
| `craftkit reload <id>` | `./gradlew :projects:<id>:craftReload` | ビルドし直して強制的にリロード |
| `craftkit lint [id]` | `craftLintAll` / `craftLint` | detekt（Java の場合は Checkstyle と SpotBugs も） |
| `craftkit format [id]` | `craftFormatAll` / `craftFormat` | Spotless で自動整形 |
| `craftkit check [id]` | `craftCheckAll` / `craftCheck` | Lint・フォーマット確認・テスト |
| `craftkit test [id]` | `craftTestAll` / `test` | 単体テスト（JUnit + MockBukkit） |
| `craftkit build [id]` | `craftBuildAll` / `craftBuild` | 品質ゲートを通してから `dist/` に単体 JAR を出力 |
| `craftkit smoke` | `craftSmokeTest` | `dist/` の全 JAR を入れた実 Paper サーバーを起動し、すべて有効になるか確認 |

## プロジェクト構成

```txt
my-server/
├── settings.gradle.kts / build.gradle.kts / gradlew
├── .editorconfig  .github/workflows/ci.yml  config/detekt/detekt.yml
├── projects/
│   └── economy/
│       ├── craftkit.yml           # id・名前・main クラス・依存関係・品質設定
│       ├── build.gradle.kts
│       └── src/main/kotlin/...    src/test/kotlin/...
├── server/                        # 開発サーバー（plugins/CraftKit/modules、data など）
└── dist/                          # 完成したプラグイン JAR
```

## ドキュメント

| | 日本語 | English |
| --- | --- | --- |
| はじめに | [docs/ja/getting-started.md](docs/ja/getting-started.md) | [docs/en/getting-started.md](docs/en/getting-started.md) |
| ガイド（DSL・Java API・craftkit.yml・サービス・テスト） | [docs/ja/guide.md](docs/ja/guide.md) | [docs/en/guide.md](docs/en/guide.md) |
| 公式拡張機能 | [docs/ja/extensions.md](docs/ja/extensions.md) | [docs/en/extensions.md](docs/en/extensions.md) |
| アーキテクチャとホットリロード | [docs/ja/architecture.md](docs/ja/architecture.md) | [docs/en/architecture.md](docs/en/architecture.md) |

[examples/](examples) はそのまま動くワークスペースで、3 つのモジュールが入っています。**Economy**（サービスを提供）、**Shop**（GUI・型付き設定・権限を使い、Economy を利用）、**HelloJava**（Java だけで実装）です。

## CraftKit 自体の開発

```sh
./gradlew build                          # 本体: コンパイル・テスト・detekt・Spotless・Checkstyle・SpotBugs
./gradlew publishToMavenLocal            # 今のソースをローカルにインストール
cd examples && ../gradlew craftBuildAll  # サンプルプラグイン（ソースを直接参照するコンポジットビルド）
../gradlew craftDev -PcraftkitAcceptEula=true   # サンプルでホットリロードを試す
```

| モジュール | 役割 |
| --- | --- |
| `api` | Java で書かれた、安定した公開インターフェースと拡張用 SPI |
| `runtime` | ライフサイクル・ResourceScope・イベント・コマンド・スケジューラー・サービス・状態 |
| `sdk` | Kotlin DSL（`CraftModule`・コマンド・タスク・コルーチン） |
| `dev-host` | Paper プラグイン CraftKit-DevHost（クラスローダー・リロード・ファイル監視） |
| `standalone` | 配布用 JAR に入る `JavaPlugin` の起動処理 |
| `gradle-plugin` | Gradle プラグイン `craftkit`・`craftkit.workspace`・`craftkit.settings` |
| `cli`、`templates` | `craftkit` コマンドとプロジェクトのテンプレート |
| `testing` | MockBukkit でテストするための `ModuleTestHarness` |
| `extensions/*` | config・gui・database・database-exposed・permissions |

コントリビュートの方法は [CONTRIBUTING.md](CONTRIBUTING.md) を見てください。

## 現状と制限

CraftKit はまだ **0.x** です。ホットリロードは**開発用サーバー**のための機能で、本番環境での無停止アップデートには対応していません。

- CraftKit を通さずに Paper API へ直接登録したものは追跡できません。リロード時に解放されるよう、`context.resources()` に登録してください。
- クラスローダーを分けているのはモジュール同士を分離するためで、**セキュリティ上のサンドボックスではありません**。信頼できるモジュールだけを読み込んでください。
- 実行中に新しいルートコマンドを追加できるかどうかは、Paper のコマンド同期の仕組みしだいです。CraftKit ではコマンドの入口を固定しておき、リロード時には処理部分だけを差し替えます。

## ライセンス

[MIT](LICENSE) © kagemorikosame。Minecraft は Mojang AB の商標です。CraftKit は Mojang および PaperMC とは関係ありません。
