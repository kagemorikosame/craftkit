# CraftKit

**English** | [日本語](README.ja.md)

[![CI](https://github.com/kagemorikosame/craftkit/actions/workflows/ci.yml/badge.svg)](https://github.com/kagemorikosame/craftkit/actions/workflows/ci.yml)
![Paper](https://img.shields.io/badge/Paper-26.3-blue)
![Kotlin](https://img.shields.io/badge/Kotlin-2.5-purple)
![JDK](https://img.shields.io/badge/JDK-25-orange)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

> **The simplicity of Skript × the developer experience of Next.js × the power of Paper plugins.**

CraftKit is a Kotlin framework for building Minecraft **Paper** plugins.

- **Hot reload without restarting the server.** Save a file. Only that module is recompiled and swapped, usually in under 100 ms.
- **Ship ordinary plugin JARs.** The same code builds to a normal Paper plugin. Servers that run it do **not** need CraftKit installed.
- **Quality checks on by default.** Lint, formatting, tests and CI come pre-configured in every new project.

```kotlin
class ExampleModule : CraftModule({
    onEnable { logger.info("Loaded!") }

    event<PlayerJoinEvent> { player.sendRich("<green>Welcome!") }

    command("hello") { reply("<gold>Hello, ${sender.name}!") }

    repeatTask(period = 20.ticks) { /* every second */ }

    onDisable { logger.info("Bye") }
})
```

## Contents

- [Features](#features)
- [How it works](#how-it-works)
- [Installation](#installation)
- [Quick start](#quick-start)
- [Commands](#commands)
- [Project layout](#project-layout)
- [Documentation](#documentation)
- [Building CraftKit itself](#building-craftkit-itself)
- [License](#license)

## Features

| | |
| --- | --- |
| ⚡ **Per-module hot reload** | Each module gets its own class loader. Listeners, commands, tasks, coroutines and services are tracked, then released when the module reloads. Failed reloads roll back. State can survive a reload. |
| 📦 **Standalone JARs** | `craftkit build` writes `dist/<Name>.jar`. It contains the runtime, with its packages relocated. It needs no DevHost and no compiler. |
| 🧩 **Kotlin DSL + Java API** | Write modules with the concise `CraftModule({ ... })` DSL, or implement the Java-friendly `craftkit.api.Module` interface. |
| 🔌 **Module-to-module services** | One module can provide `EconomyService` and other modules can use it. In development this uses the DevHost registry. In production it uses Bukkit's `ServicesManager`. |
| 🧰 **Official extensions** | Config (YAML + typed kotlinx.serialization), GUI menus, Database (HikariCP), Exposed, Permissions (with a LuckPerms adapter). |
| ✅ **Quality gate** | detekt, ktlint/Spotless, Checkstyle/SpotBugs for Java, JUnit + MockBukkit, a real-server smoke test, and a GitHub Actions workflow. All on by default. |
| 🛠 **CLI** | `craftkit new / create / dev / reload / lint / format / check / test / build / smoke`. |

## How it works

```txt
       your Kotlin / Java modules (projects/*)
                     |
          CraftKit Gradle plugin / CLI
                     |
          JVM bytecode (.class)
            /                    \
   dev module JAR           standalone plugin JAR
        |                          |
  CraftKit-DevHost            Bootstrap JavaPlugin
  (one class loader           (runtime bundled
   per module)                 and relocated)
        |                          |
  dev Paper server            any Paper server
  (hot reload)                (no CraftKit needed)
```

[docs/en/architecture.md](docs/en/architecture.md) explains how this works.

## Installation

### Requirements

- **JDK 25 or newer.** Check with `java -version`. [Temurin](https://adoptium.net/) is a good choice.
- **Git**
- Internet access on the first build, so Gradle and Paper can be downloaded.
- The development server is Paper **26.3**. It is downloaded automatically.

You do not need to install Gradle. Every project includes the Gradle Wrapper.

> **Still on Minecraft 1.21.11?** Use CraftKit **0.4.x** (JDK 21, Paper 1.21.11):
> `CRAFTKIT_VERSION=v0.4.3 sh install.sh` (PowerShell: `$env:CRAFTKIT_VERSION = "v0.4.3"`) and plugin version `0.4.3`.

### One line: install and create a workspace

Like `create-next-app`, a single command installs CraftKit (if needed) and creates a new workspace in the current folder:

```sh
# macOS / Linux
curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh -s -- new my-server --package com.example
```

```powershell
# Windows (PowerShell)
& ([scriptblock]::Create((irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1))) new my-server --package com.example
```

Everything after `new` is passed to [`craftkit new`](#commands), for example `--module economy`, `--lang java` or `--accept-eula`. The first run builds CraftKit, which takes a few minutes. Later runs find the installed version and create the workspace in seconds. Set `CRAFTKIT_FORCE=1` to rebuild anyway.

The steps below do the same thing one at a time.

### 1. Install CraftKit

CraftKit is installed from source. The steps below build it and put it in your **local Maven repository** (`~/.m2`), together with the `craftkit` CLI. Publishing to Maven Central and the Gradle Plugin Portal is on the roadmap.

**macOS / Linux**

```sh
curl -fsSL https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.sh | sh
export PATH="$HOME/.craftkit/cli/bin:$PATH"   # add this line to ~/.bashrc or ~/.zshrc
```

**Windows (PowerShell)**

```powershell
irm https://raw.githubusercontent.com/kagemorikosame/craftkit/main/scripts/install.ps1 | iex
# The script prints the folder to add to PATH: %USERPROFILE%\.craftkit\cli\bin
```

**Manual installation** (does the same as the scripts)

```sh
git clone --branch v0.5.0 https://github.com/kagemorikosame/craftkit.git
cd craftkit
./gradlew publishToMavenLocal :cli:installDist      # Windows: gradlew.bat ...
# The CLI is now in cli/build/install/craftkit/bin. Add that folder to PATH.
```

Check the installation:

```sh
craftkit --version     # CraftKit 0.5.0 (Minecraft 26.3)
craftkit doctor        # checks Java and the local Maven repository
```

### 2. Create a workspace

```sh
craftkit new my-server --package com.example
cd my-server
```

The CLI asks whether you accept the [Minecraft EULA](https://aka.ms/MinecraftEULA). You must accept it to run the development server. You can also set this later: `acceptEula.set(true)` in `build.gradle.kts`.

### 3. Start developing

```sh
craftkit dev
```

This deploys every module and starts Paper with CraftKit-DevHost. It also starts a continuous Gradle build. Edit `projects/hello/src/main/kotlin/...` and save. The module is recompiled and hot reloaded while you stay connected to `localhost:25565`.

### Using CraftKit without the CLI

`craftkit new` is optional. Any Gradle build can use CraftKit with three snippets.

`settings.gradle.kts`

```kotlin
pluginManagement {
    repositories { mavenLocal(); gradlePluginPortal(); mavenCentral() }
}
plugins {
    // includes projects/<dir> automatically and sets up the repositories
    id("io.github.kagemorikosame.craftkit.settings") version "0.5.0"
}
```

`build.gradle.kts` (root)

```kotlin
plugins { id("io.github.kagemorikosame.craftkit.workspace") }
craftkitWorkspace { acceptEula.set(true) }   // after reading https://aka.ms/MinecraftEULA
```

`projects/<id>/build.gradle.kts`, plus a [`craftkit.yml`](docs/en/guide.md#craftkityml) next to it

```kotlin
plugins { id("io.github.kagemorikosame.craftkit") }
```

## Quick start

```sh
craftkit create economy                  # Kotlin module in projects/economy
craftkit create admin-tools --lang java  # Java module
craftkit dev                             # dev server with hot reload
craftkit check                           # lint + format check + tests
craftkit build                           # dist/Economy.jar, dist/AdminTools.jar
```

Copy a JAR from `dist/` into the `plugins/` folder of any Paper 26.3 server.

Inside the game or the server console, `/craftkit` (alias `/ck`) manages the modules in development:

```txt
/craftkit list               running modules, generations, errors
/craftkit reload <id|all>    reload a module and the modules that depend on it
/craftkit info <id>          details: dependencies, scheduled tasks, state
/craftkit leaks              confirm old class loaders were garbage collected
/craftkit services | commands
```

## Commands

| CLI | Gradle | Description |
| --- | --- | --- |
| `craftkit new <name>` | – | New workspace: Gradle Wrapper, CI, quality configs |
| `craftkit create <id> [--lang java]` | – | New module under `projects/` |
| `craftkit dev` | `./gradlew craftDev` | Dev server, file watcher and hot reload |
| `craftkit server` | `./gradlew craftServer` | Dev server without the watcher |
| `craftkit reload <id>` | `./gradlew :projects:<id>:craftReload` | Rebuild and force a reload |
| `craftkit lint [id]` | `craftLintAll` / `craftLint` | detekt (+ Checkstyle and SpotBugs for Java) |
| `craftkit format [id]` | `craftFormatAll` / `craftFormat` | Auto-format with Spotless |
| `craftkit check [id]` | `craftCheckAll` / `craftCheck` | Lint, format check and tests |
| `craftkit test [id]` | `craftTestAll` / `test` | Unit tests (JUnit + MockBukkit) |
| `craftkit build [id]` | `craftBuildAll` / `craftBuild` | Quality gate, then the standalone JAR in `dist/` |
| `craftkit smoke` | `craftSmokeTest` | Starts a real Paper server with every `dist/` JAR and checks that each one enables |

## Project layout

```txt
my-server/
├── settings.gradle.kts / build.gradle.kts / gradlew
├── .editorconfig  .github/workflows/ci.yml  config/detekt/detekt.yml
├── projects/
│   └── economy/
│       ├── craftkit.yml           # id, name, main, dependencies, quality switches
│       ├── build.gradle.kts
│       └── src/main/kotlin/...    src/test/kotlin/...
├── server/                        # dev server (plugins/CraftKit/modules, data, ...)
└── dist/                          # finished plugin JARs
```

## Documentation

| | English | 日本語 |
| --- | --- | --- |
| Getting started | [docs/en/getting-started.md](docs/en/getting-started.md) | [docs/ja/getting-started.md](docs/ja/getting-started.md) |
| Guide (DSL, Java API, craftkit.yml, services, testing) | [docs/en/guide.md](docs/en/guide.md) | [docs/ja/guide.md](docs/ja/guide.md) |
| Official extensions | [docs/en/extensions.md](docs/en/extensions.md) | [docs/ja/extensions.md](docs/ja/extensions.md) |
| Architecture and hot reload | [docs/en/architecture.md](docs/en/architecture.md) | [docs/ja/architecture.md](docs/ja/architecture.md) |

The [examples/](examples) folder is a working workspace with three modules: **Economy** (provides a service), **Shop** (GUI, typed config and permissions; uses Economy) and **HelloJava** (plain Java).

## Building CraftKit itself

```sh
./gradlew build                          # framework: compile, tests, detekt, Spotless, Checkstyle, SpotBugs
./gradlew publishToMavenLocal            # install the current sources locally
cd examples && ../gradlew craftBuildAll  # example plugins (composite build against the sources)
../gradlew craftDev -PcraftkitAcceptEula=true   # try hot reload with the examples
```

| Module | Purpose |
| --- | --- |
| `api` | Stable public interfaces and the extension SPI, written in Java |
| `runtime` | Lifecycle, ResourceScope, events, commands, scheduler, services and state |
| `sdk` | Kotlin DSL: `CraftModule`, commands, tasks, coroutines |
| `dev-host` | CraftKit-DevHost Paper plugin: class loaders, reloads, file watcher |
| `standalone` | `JavaPlugin` bootstrap bundled into distributable JARs |
| `gradle-plugin` | `craftkit`, `craftkit.workspace` and `craftkit.settings` Gradle plugins |
| `cli`, `templates` | `craftkit` command line and project templates |
| `testing` | `ModuleTestHarness` for MockBukkit tests |
| `extensions/*` | config, gui, database, database-exposed, permissions |

See [CONTRIBUTING.md](CONTRIBUTING.md) to contribute.

## Status and limitations

CraftKit is **0.x**. Hot reload is meant for **development servers**. It does not provide zero-downtime updates in production.

- Resources you register directly with the Paper API, not through CraftKit, cannot be tracked. Register them in `context.resources()` so they are released on reload.
- Separate class loaders isolate modules but are **not a security sandbox**. Only load modules you trust.
- A module can only add brand-new root commands at runtime if Paper's command sync allows it. Commands are routed through stable entry points so that a reload only swaps the handler.

## License

[MIT](LICENSE) © kagemorikosame. Minecraft is a trademark of Mojang AB. CraftKit is not affiliated with Mojang or PaperMC.
