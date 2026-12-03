# Changelog

All notable changes to this project are documented here. The format is based on
[Keep a Changelog](https://keepachangelog.com/) and the project follows [Semantic Versioning](https://semver.org/)
(public API: `craftkit.api`, `craftkit.sdk`, Gradle plugin DSL).

## [Unreleased]

## [0.5.1] - 2026-12-03

### Added
- One-line install and scaffold, like `create-next-app`: arguments after `--` (PowerShell: script arguments)
  are passed to the CLI, e.g. `curl -fsSL .../install.sh | sh -s -- new my-server`. If the requested version
  is already installed the build is skipped (`CRAFTKIT_FORCE=1` rebuilds), so later runs take seconds.

### Fixed
- The install scripts check the JDK that Gradle and the CLI actually use (`JAVA_HOME` first, then `java` on
  `PATH`) and report which one they found.
- `install.ps1` no longer fails on Windows PowerShell 5.1 when `java -version` writes to stderr.
- `craftkit new` only asks about the EULA on an interactive terminal. On JDK 22+ `System.console()` is
  non-null even when input is redirected.
- `craftkit new` prints a normalized workspace path (no `.\` segment).

## [0.5.0] - 2026-12-03

Minecraft 26.x support. **Breaking:** CraftKit now requires JDK 25 and targets Paper 26.3. Projects that stay on
Minecraft 1.21.11 should keep using CraftKit 0.4.x (`CRAFTKIT_VERSION=v0.4.3`).

### Changed
- Paper API `26.3.build.200-stable` (was `1.21.11-R0.1-SNAPSHOT`); the dev server and `craftSmokeTest` run
  Paper 26.3. The build matches MockBukkit, and plugins compiled against it run on newer 26.3 builds.
- MockBukkit `mockbukkit-v26.3:4.130.0` (was `mockbukkit-v1.21:4.116.3`).
- JDK 25 is required (was 21). All modules, generated projects and CI compile for Java 25.
- Default `api-version` for new modules and `craftkit.yml` files without one is `26.3` (was `1.21`).
- The install scripts check for the JDK the selected version needs: 21 for 0.4.x, 25 for 0.5+.

### Fixed
- The `craftkit` CLI no longer prints JNA "restricted method" warnings on JDK 24+.

## [0.4.3] - 2026-12-03

### Changed
- Kotlin 2.5.0 (was 2.4.21). The Gradle plugins are compiled with language/API version 2.2, the minimum
  Kotlin 2.5 supports, which stays compatible with the Kotlin runtime embedded in Gradle 9.
- google-java-format 2.0.0 (was 1.35.0) for Java modules.

## [0.4.2] - 2026-12-03

### Changed
- GitHub Actions updated to the latest stable majors: `actions/checkout@v7`, `actions/setup-java@v6`,
  `gradle/actions/setup-gradle@v6` and `actions/upload-artifact@v7`. This applies to CraftKit's own workflows
  and to the CI workflow that `craftkit new` generates. All of them run on Node.js 24.

## [0.4.1] - 2026-12-03

### Fixed
- `gradlew` and `scripts/install.sh` are now executable in the repository, so builds work on Linux and macOS.
- New Java modules created by `craftkit create --lang java` pass `craftkit check` whatever the module name.
  Before, google-java-format wrapped the generated code differently for longer names such as `admin-tools`.
- The install script no longer prints Git's "detached HEAD" notice.

## [0.4.0] - 2026-12-03

First public release, covering roadmap v0.1 – v0.4.

### Added
- `api`: Java-compatible public API (`Module`, `ModuleContext`, events, commands, scheduler, services,
  state, `ResourceScope`) and the extension SPI (`ExtensionFactory`).
- `runtime`: shared lifecycle, resource tracking, command routing, service registries, JSON-only state store.
- `sdk`: Kotlin DSL (`CraftModule`, `event`, `command`, `commandGroup`, `repeatTask`, coroutines, services,
  state delegates, MiniMessage helpers).
- `dev-host`: per-module class loaders, hot reload of changed JARs, dependent reloads, pre-validation and
  rollback, state hand-over, leak tracking, `/craftkit` command, file watcher.
- `standalone`: bootstrap plugin; distributable JARs with relocated runtime.
- `gradle-plugin`: `craftkit`, `craftkit.workspace`, `craftkit.settings` plugins; `craftDev`, `craftBuild`,
  quality gate (detekt, Spotless/ktlint, google-java-format, Checkstyle, SpotBugs, JUnit), `craftSmokeTest`.
- `cli`: `craftkit new / create / dev / server / reload / list / lint / format / check / test / build / smoke / doctor`.
- `testing`: `ModuleTestHarness` (MockBukkit) with simulated hot reloads.
- Extensions: config (YAML + typed), gui, database (HikariCP), database-exposed, permissions (LuckPerms adapter).
- Templates (Kotlin / Java modules, workspace with CI) and examples (Economy, Shop, HelloJava).
- Documentation in English and Japanese.
