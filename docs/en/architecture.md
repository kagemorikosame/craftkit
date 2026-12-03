# Architecture and hot reload

**English** | [日本語](../ja/architecture.md)

## Goals

1. Change code and see the result **without restarting the server**. Only the module you changed is reloaded.
2. Distribute the **same game logic** as an ordinary Paper plugin JAR that does not depend on CraftKit.
3. Make quality checks (lint, format, tests, CI) the default.
4. Let users extend CraftKit through public APIs and an SPI, without modifying the framework.

CraftKit has no custom language or interpreter. Modules are plain Kotlin/Java, compiled by the normal Kotlin/JVM compiler through Gradle.

## Components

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

All three hosts (DevHost, standalone and tests) run the same `ModuleInstance` lifecycle. They differ only in a small `ModuleHost` interface: which service registry is used, how commands are bridged, where the data folder is, and the log name.

## Development mode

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

### Reload sequence

1. **Prepare.** For the changed module and every module that depends on it, the new JAR is copied to a JAR for the new generation and gets a new class loader. Dependents are included because they must link against the new contract classes.
2. **Pre-validate.** The main classes are loaded and checked. If this fails, the running generation **is not touched**.
3. **Stop** the old generations, dependents first. `onDisable` runs, the `ResourceScope` is closed, and state is captured as JSON.
4. **Start** the new generations, dependencies first, with the restored state.
5. If enabling fails, **roll back**. Whatever was started is stopped, and the previous generations are restarted from their still-open class loaders.
6. **Commit.** The old class loaders are closed and handed to the leak tracker (`/craftkit leaks`).

### What is released

| Resource | Behaviour on reload |
| --- | --- |
| Event listeners | one Bukkit `Listener` per subscription, unregistered individually |
| Commands | stable `RouterCommand` per name; only the handler is swapped |
| Tasks | cancelled; running async tasks are awaited up to 3 s |
| Coroutines | the module `CoroutineScope` is cancelled |
| Services | unregistered; listeners are notified; dependents reloaded |
| Extensions | closed (menus closed, pools closed, permissions removed) |
| State | JSON-only values handed to the next generation |
| Class loader | closed; weak reference tracked for leak detection |

Verified behaviour, from automated tests and real Paper 1.21.11 runs:

- 100 consecutive reloads leave exactly one listener and one task. Every retired class loader is garbage collected.
- A failing `onEnable` rolls back to the previous generation.
- Reloading a provider reloads its dependents in the correct order.
- Generation JARs are deleted on Windows after a clean stop.

### Known limits

- Hot reload is for **development servers**. It does not provide zero-downtime updates in production.
- Anything registered directly with the Paper API cannot be tracked automatically. Use `context.resources()`.
- Class loader isolation is **not a sandbox**. Modules are trusted code.
- Side effects outside the server, such as database writes, are not rolled back when a reload fails.
- Changing a service contract reloads the modules that depend on it. If a dependent no longer compiles, Gradle reports it and the running versions are kept.

## Standalone mode

`craftBuild` creates a shadow JAR:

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

- The Paper API is `compileOnly`. DevHost, the compiler and the file watcher are not included.
- Relocation keeps CraftKit and Kotlin private to each plugin, so many CraftKit plugins can run on one server. `craftSmokeTest` checks this on a real server.
- `META-INF/services` files are merged and relocated, so extensions are found by `ServiceLoader`.
- Services go through Bukkit's `ServicesManager`. Module dependencies become `depend`/`softdepend` in `plugin.yml`.

## Quality pipeline

| Step | dev (save / reload) | build (`craftBuild`) | CI |
| --- | --- | --- | --- |
| Compile / type check | ✔ | ✔ | ✔ |
| Lint (detekt, Checkstyle, SpotBugs) | optional (`run-on-save`) | ✔ (`fail-on-build`) | ✔ |
| Format check (Spotless) | – | ✔ (`check-on-build`) | ✔ |
| Auto-format | explicit (`craftkit format`) or `auto-format-on-save` | – | – |
| Unit tests (JUnit + MockBukkit) | optional | ✔ (`run-on-build`) | ✔ |
| Real Paper smoke test | – | `craftkit smoke` | ✔ |

If a quality step fails, no JAR is written to `dist/`.

## Roadmap

- Publish to Maven Central and the Gradle Plugin Portal, so the local install is no longer needed.
- Minecraft-specific lint rules: Paper API calls from async code, blocking database calls on the main thread, unmanaged listeners/threads, references to old class loaders.
- Folia support and more integration adapters (Vault, PlaceholderAPI, WorldGuard).
- Dynamic installation and hot reload of extensions themselves.
