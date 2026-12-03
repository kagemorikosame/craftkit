package craftkit.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property

/**
 * `craftkit { }` block of a module project. Most settings come from `craftkit.yml`; these are the
 * build-only knobs.
 */
abstract class CraftKitExtension {
    /** Paper API version compiled against. */
    abstract val paperVersion: Property<String>

    /** Root package for relocated libraries inside the standalone JAR (default: `<main package>.shaded`). */
    abstract val relocationPrefix: Property<String>

    /** Extra packages to relocate in the standalone JAR (e.g. `com.zaxxer.hikari`). */
    abstract val relocations: ListProperty<String>

    /** Relocate the Kotlin standard library and kotlinx (recommended when several CraftKit JARs share a server). */
    abstract val relocateKotlin: Property<Boolean>

    /** Development server directory (`craftDeploy` writes to `<dir>/plugins/CraftKit/modules`). */
    abstract val serverDirectory: DirectoryProperty

    /** Where `craftBuild` copies the finished plugin JAR. */
    abstract val distDirectory: DirectoryProperty

    /** Adds a package to relocate in the standalone JAR. */
    fun relocate(packageName: String) {
        relocations.add(packageName)
    }
}
