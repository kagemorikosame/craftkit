plugins {
    id("craftkit.kotlin-base")
    application
}

description = "craftkit command line: create workspaces/modules and drive the Gradle tasks."

dependencies {
    implementation(libs.clikt)
}

application {
    mainClass.set("craftkit.cli.MainKt")
    applicationName = "craftkit"
    // Mordant loads JNA for terminal features; JDK 24+ warns unless native access is granted.
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

// Bundle templates/ and the Gradle wrapper so `craftkit new` works offline.
val bundleTemplates by tasks.registering(Sync::class) {
    val version = project.version.toString()
    val minecraft =
        versionCatalogs
            .named("libs")
            .findVersion("minecraft")
            .get()
            .requiredVersion
    inputs.property("version", version)
    inputs.property("minecraft", minecraft)
    into(layout.buildDirectory.dir("generated/templates"))
    into("craftkit-templates") {
        from(rootProject.file("templates")) { exclude("README.md") }
        into("wrapper") {
            from(rootProject.file("gradlew"))
            from(rootProject.file("gradlew.bat"))
            into("gradle/wrapper") { from(rootProject.file("gradle/wrapper")) }
        }
    }
    doLast {
        val root = destinationDir.resolve("craftkit-templates")
        val files =
            root
                .walkTopDown()
                .filter { it.isFile }
                .map { it.relativeTo(root).invariantSeparatorsPath }
                .sorted()
                .toList()
        root.resolve("index.txt").writeText(files.joinToString("\n"))
        root.resolve("versions.properties").writeText("craftkit=$version\nminecraft=$minecraft\n")
    }
}

sourceSets.main {
    resources.srcDir(bundleTemplates)
}
