rootProject.name = "craftkit"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") { name = "papermc" }
        gradlePluginPortal()
    }
}

include(
    "api",
    "runtime",
    "sdk",
    "dev-host",
    "standalone",
    "testing",
    "gradle-plugin",
    "cli",
    "extensions:config",
    "extensions:gui",
    "extensions:database",
    "extensions:database-exposed",
    "extensions:permissions",
)

// Published artifact names: extensions:gui -> extension-gui
project(":extensions:config").name = "extension-config"
project(":extensions:gui").name = "extension-gui"
project(":extensions:database").name = "extension-database"
project(":extensions:database-exposed").name = "extension-database-exposed"
project(":extensions:permissions").name = "extension-permissions"
