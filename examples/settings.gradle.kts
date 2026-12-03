// Example workspace. It uses the CraftKit sources of this repository through a composite build,
// so changes to the framework are picked up immediately. A real workspace (created with
// `craftkit new`) uses the published artifacts instead - see templates/workspace.
pluginManagement {
    includeBuild("..")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("io.github.kagemorikosame.craftkit.settings")
}

includeBuild("..")

rootProject.name = "craftkit-examples"
