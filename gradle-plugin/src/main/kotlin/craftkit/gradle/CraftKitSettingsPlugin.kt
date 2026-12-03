package craftkit.gradle

import org.gradle.api.Plugin
import org.gradle.api.initialization.Settings
import java.io.File

/**
 * `id("io.github.kagemorikosame.craftkit.settings")` in `settings.gradle.kts`:
 * - includes every `projects/<dir>` containing a `craftkit.yml` as `:projects:<dir>`
 * - configures repositories (Maven Central, PaperMC, and the local Maven repo for CraftKit itself)
 *
 * Disable auto-include with `craftkit.autoInclude=false` in gradle.properties.
 */
class CraftKitSettingsPlugin : Plugin<Settings> {
    override fun apply(settings: Settings) {
        settings.dependencyResolutionManagement.repositories.apply {
            mavenLocal {
                content { includeGroup(BuildInfo.GROUP) }
            }
            mavenCentral()
            maven {
                name = "papermc"
                setUrl("https://repo.papermc.io/repository/maven-public/")
            }
        }
        val autoInclude =
            settings.providers
                .gradleProperty("craftkit.autoInclude")
                .orNull
                ?.toBoolean() ?: true
        if (!autoInclude) return
        val projectsDir = File(settings.rootDir, "projects")
        projectsDir
            .listFiles()
            .orEmpty()
            .filter { it.isDirectory && File(it, "craftkit.yml").isFile }
            .sortedBy { it.name }
            .forEach { dir -> settings.include(":projects:${dir.name}") }
    }
}
