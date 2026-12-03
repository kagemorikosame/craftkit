package craftkit.devhost

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.listDirectoryEntries

/** Directory layout under `plugins/CraftKit/`. */
class DevHostDirs(
    root: Path,
) {
    /** Gradle (`craftDeploy`) drops module JARs here. */
    val modules: Path = root.resolve("modules")

    /** Per-module data folders. */
    val data: Path = root.resolve("data")

    /** Private copies of each loaded generation (the source JAR is never locked). */
    val generations: Path = root.resolve(".generations")

    /** Trigger files: `<id>.reload`, `all.reload`. */
    val control: Path = root.resolve("control")

    fun create() {
        listOf(modules, data, generations, control).forEach { Files.createDirectories(it) }
        // Clean generation copies left behind by a previous run (Windows file locks).
        runCatching { generations.listDirectoryEntries("*.jar").forEach { Files.deleteIfExists(it) } }
    }
}
