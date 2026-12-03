# Getting started

**English** | [日本語](../ja/getting-started.md)

This tutorial builds a small plugin from scratch, hot reloads it, and packages it as a normal Paper plugin JAR.

## 1. Install

Follow the [installation steps in the README](../../README.md#installation). Afterwards these commands should work:

```sh
craftkit --version
craftkit doctor
```

## 2. Create a workspace

```sh
craftkit new my-server --package com.example
cd my-server
```

> Tip: the installer can do steps 1 and 2 in one line, for example
> `curl -fsSL .../install.sh | sh -s -- new my-server --package com.example`.
> See [One line: install and create a workspace](../../README.md#one-line-install-and-create-a-workspace).

| Option | Default | Meaning |
| --- | --- | --- |
| `--package` | `com.example` | Base package. A module `economy` becomes `com.example.economy` |
| `--module` | `hello` | First module to create (`--no-module` to skip) |
| `--lang` | `kotlin` | Language of the first module: `kotlin` or `java` |
| `--accept-eula` | asks | Accept the [Minecraft EULA](https://aka.ms/MinecraftEULA) for the dev server |

## 3. Run the development server

```sh
craftkit dev        # same as ./gradlew craftDev
```

`craftDev` does three things:

1. It builds every module and copies it to `server/plugins/CraftKit/modules/`.
2. It starts a second Gradle process, `craftDeployAll --continuous`, which watches your sources.
3. It starts Paper 26.3 with **CraftKit-DevHost**. The console stays interactive.

Connect to `localhost:25565` in Minecraft 26.3. The server runs in online mode by default. You can edit `server/server.properties` as usual.

## 4. Edit and hot reload

Open `projects/hello/src/main/kotlin/com/example/hello/HelloModule.kt` and change the welcome message:

```kotlin
event<PlayerJoinEvent> {
    joins++
    player.sendRich("<rainbow>Hot reloaded! <gray>(join #$joins)")
}
```

Save the file. The console prints:

```txt
[CraftKit] Reloaded module 'hello' v1.0.0 (generation #2) in 48ms
```

Rejoin and you will see the new message. The `joins` counter kept its value because it is stored with `state.int("joins")`.

If the code does not compile, Gradle prints the error and the running version stays active. If the new version throws in `onEnable`, DevHost rolls back to the previous generation.

## 5. Add a module

```sh
craftkit create economy
craftkit create admin-tools --lang java
```

New modules are picked up automatically. The settings plugin includes every `projects/*/craftkit.yml`. Restart `craftkit dev` once so the watcher sees the new project.

## 6. Test

```sh
craftkit test            # all modules
craftkit test economy    # a single module
```

Tests run on [MockBukkit](https://github.com/MockBukkit/MockBukkit) through `ModuleTestHarness`. The harness can even simulate hot reloads. See [guide.md#testing](guide.md#testing).

## 7. Quality checks

```sh
craftkit format     # auto-format (Spotless + ktlint / google-java-format)
craftkit lint       # detekt (+ Checkstyle / SpotBugs for Java)
craftkit check      # lint + format check + tests
```

Each module turns these on or off in its `craftkit.yml` (`quality:` section). By default they all run, and `craftkit build` refuses to produce a JAR when one of them fails.

## 8. Build plugin JARs

```sh
craftkit build
ls dist/      # Hello.jar  Economy.jar  AdminTools.jar
```

Each JAR is an ordinary Paper plugin. CraftKit's runtime and Kotlin are bundled inside it, with their packages relocated. Copy the JAR to any Paper 26.3 server; that server does not need CraftKit.

To confirm the JARs work without DevHost:

```sh
craftkit smoke      # boots a real Paper server with dist/*.jar and checks each plugin enables
```

## 9. CI

`.github/workflows/ci.yml` is generated for you. On every push it does the following:

1. Installs CraftKit from the tag that matches your version.
2. Runs `craftCheckAll`.
3. Runs `craftBuildAll`.
4. Runs `craftSmokeTest`. This step passes `-PcraftkitAcceptEula=true`, which accepts the Minecraft EULA for the CI server. Remove this step if you do not want that.
5. Uploads the plugin JARs as artifacts.

## Next steps

- [Guide](guide.md): DSL reference, Java API, `craftkit.yml`, services between modules, state, testing
- [Extensions](extensions.md): config, GUI, database, permissions
- [Architecture](architecture.md): how hot reload works and what you must keep in mind
