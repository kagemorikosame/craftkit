# Guide

**English** | [日本語](../ja/guide.md)

- [Modules](#modules)
- [craftkit.yml](#craftkityml)
- [Kotlin DSL reference](#kotlin-dsl-reference)
- [Java API](#java-api)
- [State that survives reloads](#state-that-survives-reloads)
- [Services between modules](#services-between-modules)
- [Resources you manage yourself](#resources-you-manage-yourself)
- [Testing](#testing)
- [Gradle configuration](#gradle-configuration)

## Modules

A **module** is one feature, and it becomes one plugin when distributed. Its entry point implements `craftkit.api.Module`:

```java
public interface Module {
  void enable(ModuleContext context) throws Exception;
  default void disable(ModuleContext context) throws Exception {}
}
```

Kotlin users usually extend `craftkit.sdk.CraftModule` instead. The class must have a public no-argument constructor. A Kotlin `object` also works.

The definition block runs **every time the module is enabled**, including after each hot reload. Everything registered through the context or DSL is released when the module is disabled. Do not keep module objects in static fields or in other plugins.

## craftkit.yml

Each module directory contains a `craftkit.yml`:

```yaml
id: economy                 # unique, lower-case: [a-z0-9][a-z0-9_-]*
name: Economy               # plugin name in the distributed JAR (default: id)
version: 1.0.0              # default: Gradle project version
main: com.example.economy.EconomyModule
api-version: "1.21"
description: Simple economy
authors: [you]
website: https://example.com

dependencies:
  required: [Vault]         # Paper plugins -> plugin.yml depend
  optional: [LuckPerms]     # Paper plugins -> plugin.yml softdepend
  modules:                  # other CraftKit modules of the workspace
    required: [core]        #   -> compileOnly dependency + depend
    optional: [quests]      #   -> compileOnly dependency + softdepend
  # shorthand: `modules: [core]` means required

development:
  hot-reload: true          # false: DevHost only reloads on /craftkit reload <id>
  preserve-state: true      # keep context.state() across reloads

quality:
  lint:
    enabled: true           # detekt (+ Checkstyle / SpotBugs for Java)
    run-on-save: false      # also lint after each dev deploy
    fail-on-build: true     # lint failures block craftBuild
  format:
    enabled: true           # Spotless
    auto-format-on-save: false
    check-on-build: true
  test:
    enabled: true
    run-on-build: true

build:
  standalone: true          # false: no distributable JAR (dev-only module)
```

The Gradle plugin reads this file. It generates a normalized `craftkit.yml` and `plugin.yml`, and it wires up dependencies and quality tasks.

## Kotlin DSL reference

```kotlin
import craftkit.sdk.*

class ShopModule : CraftModule({
    // ----- properties
    id; logger; server; plugin; mode; isDevelopment; dataFolder; state; services; scheduler; context

    // ----- lifecycle
    onEnable { }                    // after the definition block finished
    onDisable { }                   // before resources are released
    onClose { }                     // low level: runs when the scope closes
    myThread.closeWithModule()      // any AutoCloseable

    // ----- events (receiver = the event)
    event<PlayerJoinEvent> { player.sendRich("<green>Hi") }
    event<BlockBreakEvent>(priority = EventPriority.HIGH, ignoreCancelled = true) { isCancelled = true }

    // ----- commands
    command("hello", "hi", description = "Greets", permission = "shop.hello",
        tabComplete = { Completions.onlinePlayers() }) {
        val target = arg(0) ?: sender.name       // also: requireArg, intArg, doubleArg, playerArg
        reply("<gold>Hello $target")             // MiniMessage
        if (!isPlayer) fail("Players only")      // red error message, stops the command
    }
    commandGroup("shopadmin", permission = "shop.admin") {
        sub("reload", description = "Reload prices") { reply("ok") }
        sub("give", usage = "<player> <item>", tabComplete = { Completions.onlinePlayers() }) {
            val p = playerArg(0)
        }
        default { reply("<red>Unknown sub command") }  // optional; a help listing is generated otherwise
    }

    // ----- tasks
    repeatTask(period = 20.ticks) { }                // or period = 5.seconds (kotlin.time)
    repeatTask(period = 5.seconds, async = true) { }
    delayedTask(40.ticks) { }
    asyncTask { }

    // ----- coroutines (cancelled when the module stops)
    launch {
        val data = offMainThread { http.get(url) }   // Dispatchers.IO
        player.sendMessage(data)                     // back on the server thread
        waitTicks(20.ticks)
    }

    // ----- services
    provide<EconomyService>(MyEconomy())
    val economy = service<EconomyService>()          // ServiceRef: re-resolved on each use
    watchService<EconomyService> { impl -> logger.info("economy now $impl") }

    // ----- extensions & text
    val gui = extension<Gui>()
    text("<red>MiniMessage")                         // -> Component
    broadcast("<yellow>Server message")
})
```

Notes:

- Commands are registered on a stable entry point owned by the host. A hot reload only swaps the handler, so players keep tab completion. In development the fallback prefix is `craftkit:`. In standalone JARs it is the lower-case plugin name.
- Exceptions thrown by handlers are logged with the module id. Players see a generic message. `CommandFailure` (`fail("...")`) is shown to the sender as is.
- Calling the Paper API from asynchronous code is not safe. Switch back with `onMainThread { }`, `scheduler.callSync { }`, or a `launch { }` coroutine. Coroutines run on the main thread unless you use `offMainThread`.

## Java API

Everything in the DSL is also available from Java through `ModuleContext`:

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

| `ModuleContext` | Purpose |
| --- | --- |
| `description()`, `id()`, `mode()` | Parsed `craftkit.yml`, `DEVELOPMENT` / `STANDALONE` / `TEST` |
| `plugin()`, `server()`, `logger()` | Host plugin (DevHost or the plugin itself), server, module logger |
| `dataFolder()` | `plugins/CraftKit/data/<id>` in development, `plugins/<Name>` in standalone |
| `events()`, `commands()`, `scheduler()` | Registrations released automatically |
| `services()`, `state()`, `resources()` | Services, state that survives reloads, `ResourceScope` |
| `extension(type)`, `findExtension(type)` | Official / third-party extensions |
| `resource(path)`, `saveDefaultResource(path)` | Files packaged in the module JAR |

## State that survives reloads

`context.state()` (Kotlin: `state`) is a key/value store. When `preserve-state: true`, DevHost passes it to the next generation of the module, and it saves it to `data/<id>/.craftkit-state.json` when the server stops.

```kotlin
var visits by state.int("visits")          // also long, double, boolean, string delegates
state.put("balances", mapOf(uuid.toString() to 12.5))
val balances = state.getMap("balances")
```

Only JSON-compatible values are accepted: `String`, numbers, `Boolean`, `UUID`, enums, `List`, and `Map` with string keys. If you store an object from your module, the old class loader could never be freed, so the store rejects such values with `IllegalArgumentException`.

The usual pattern: rebuild your in-memory objects from `state` when the module enables, and write them back in `onDisable` (and periodically).

In standalone JARs the store is in memory only. Use files or a database for data that must survive a server restart.

## Services between modules

1. The providing module declares a contract interface and provides an implementation:

   ```kotlin
   // projects/economy: com.example.economy.api.EconomyService
   provide<EconomyService>(Balances())
   ```

2. The consuming module declares the dependency in `craftkit.yml`:

   ```yaml
   dependencies:
     modules:
       required: [economy]
   ```

   The Gradle plugin adds `compileOnly(project(":projects:economy"))`. The contract classes are **not** bundled twice. They come from the provider at runtime.

3. Use a `ServiceRef`. Do not store the implementation object:

   ```kotlin
   val economy = service<EconomyService>()
   command("buy") { economy.get().withdraw(player.uniqueId, 10.0) }
   ```

| | Development (DevHost) | Standalone JAR |
| --- | --- | --- |
| Registry | DevHost service registry | Bukkit `ServicesManager` |
| Class sharing | dependent class loaders delegate to the provider's | Paper plugin class loaders (`depend` in plugin.yml) |
| Reload of the provider | dependents are reloaded too, in dependency order | normal plugin restart |

Tips: keep contracts small, put them in their own package (`...api`), and prefer Java/JDK types in their signatures. Kotlin's standard library is relocated separately in each distributed JAR, so a signature that uses Kotlin-only types (function types, `suspend`) cannot be shared between two plugins.

## Resources you manage yourself

When you use the Paper API directly (custom threads, `Bukkit.getPluginManager().registerEvents`, sockets, ...), CraftKit cannot see it. Register the cleanup:

```kotlin
val executor = Executors.newSingleThreadExecutor()
onClose { executor.shutdownNow() }
// or: context.resources().register(AutoCloseable { executor.shutdownNow() })
```

Do not keep references to module classes in other plugins, static fields of shared libraries, or `ThreadLocal`s. Afterwards, `/craftkit leaks` tells you whether old generations were garbage collected.

## Testing

`craftkit-testing` is added to every module's test classpath:

```kotlin
class EconomyModuleTest {
    private lateinit var harness: ModuleTestHarness

    @BeforeTest fun setUp() { harness = ModuleTestHarness.start() }   // MockBukkit server
    @AfterTest fun tearDown() = harness.close()

    @Test
    fun `balances survive a hot reload`() {
        val ctx = harness.load(EconomyModule())          // reads craftkit.yml from the test classpath
        val alice = harness.player("alice")
        harness.command(alice, "pay bob 10")
        harness.tick(20)                                 // advance the scheduler
        val reloaded = harness.reload("economy")         // disable, JSON round trip of state, enable
        assertEquals(1, reloaded.state().getInt("joins", 0))
    }
}
```

`harness.load(description) { factory() }` loads modules without a `craftkit.yml`, for example a dependency module. `ModuleTestHarness.describe(module, id)` creates a minimal description.

For a real-server check, run `craftkit smoke` (`craftSmokeTest`).

## Gradle configuration

```kotlin
// projects/<id>/build.gradle.kts
plugins { id("io.github.kagemorikosame.craftkit") }

craftkit {
    paperVersion.set("1.21.11-R0.1-SNAPSHOT")   // Paper API to compile against
    relocate("com.zaxxer.hikari")               // extra packages to relocate in the standalone JAR
    relocateKotlin.set(true)                    // relocate kotlin/kotlinx (default)
    relocationPrefix.set("com.example.economy.shaded")   // default: <main package>.shaded
}

dependencies {
    implementation("io.github.kagemorikosame.craftkit:extension-gui:0.4.2")
    implementation("com.google.code.gson:gson:2.11.0")    // bundled into both JARs
    compileOnly("net.luckperms:api:5.5")                  // provided by another plugin
}
```

```kotlin
// build.gradle.kts (root)
craftkitWorkspace {
    minecraftVersion.set("1.21.11")
    acceptEula.set(true)
    jvmArgs.set(listOf("-Xmx4G"))
    watch.set(true)               // start the continuous build with craftDev
}
```

Gradle properties: `-PcraftkitAcceptEula=true`, `-PcraftkitNoWatch=true`, `-Pcraftkit.serverDir=<dir>`, and `craftkit.autoInclude=false` (in `gradle.properties`, to disable the automatic `projects/*` include).
