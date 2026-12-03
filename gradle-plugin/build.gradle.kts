import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    `java-gradle-plugin`
    id("craftkit.gradle-plugin")
    id("craftkit.publishing")
}

description = "CraftKit Gradle plugins: module build (dev JAR, standalone JAR, quality gate) and workspace tasks (craftDev)."

dependencies {
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.kotlin.serialization.plugin)
    implementation(libs.shadow.gradle.plugin)
    implementation(libs.run.paper.gradle.plugin)
    implementation(libs.spotless.gradle.plugin)
    implementation(libs.detekt.gradle.plugin)
    implementation(libs.spotbugs.gradle.plugin)
    implementation(libs.snakeyaml)
    testImplementation(gradleTestKit())
}

kotlin {
    compilerOptions {
        // Stay compatible with the Kotlin runtime embedded in Gradle.
        apiVersion.set(KotlinVersion.KOTLIN_2_2)
        languageVersion.set(KotlinVersion.KOTLIN_2_2)
    }
}

gradlePlugin {
    website.set("https://github.com/kagemorikosame/craftkit")
    vcsUrl.set("https://github.com/kagemorikosame/craftkit")
    plugins {
        create("craftkitModule") {
            id = "io.github.kagemorikosame.craftkit"
            implementationClass = "craftkit.gradle.CraftKitModulePlugin"
            displayName = "CraftKit module"
            description = "Builds a CraftKit module: hot-reload dev JAR, standalone Paper plugin JAR and quality gate."
            tags.set(listOf("minecraft", "paper", "plugin", "kotlin", "hot-reload"))
        }
        create("craftkitWorkspace") {
            id = "io.github.kagemorikosame.craftkit.workspace"
            implementationClass = "craftkit.gradle.CraftKitWorkspacePlugin"
            displayName = "CraftKit workspace"
            description = "Development server with CraftKit-DevHost and aggregate tasks (craftDev, craftBuildAll, ...)."
            tags.set(listOf("minecraft", "paper", "plugin"))
        }
        create("craftkitSettings") {
            id = "io.github.kagemorikosame.craftkit.settings"
            implementationClass = "craftkit.gradle.CraftKitSettingsPlugin"
            displayName = "CraftKit settings"
            description = "Auto-includes projects/* and configures repositories for a CraftKit workspace."
            tags.set(listOf("minecraft", "paper", "plugin"))
        }
    }
}

// Versions baked into the plugin so a workspace only declares the CraftKit version once.
val generateBuildInfo by tasks.registering {
    val catalog = versionCatalogs.named("libs")
    val values =
        mapOf(
            "GROUP" to project.group.toString(),
            "VERSION" to project.version.toString(),
            "KOTLIN" to catalog.findVersion("kotlin").get().requiredVersion,
            "PAPER_API" to catalog.findVersion("paper").get().requiredVersion,
            "MINECRAFT" to catalog.findVersion("minecraft").get().requiredVersion,
            "MOCKBUKKIT" to catalog.findVersion("mockbukkit").get().requiredVersion,
            "JUNIT" to catalog.findVersion("junit").get().requiredVersion,
            "KTLINT" to catalog.findVersion("ktlint").get().requiredVersion,
            "GOOGLE_JAVA_FORMAT" to catalog.findVersion("googleJavaFormat").get().requiredVersion,
            "CHECKSTYLE" to catalog.findVersion("checkstyle").get().requiredVersion,
            "SPOTBUGS" to catalog.findVersion("spotbugsTool").get().requiredVersion,
        )
    inputs.properties(values)
    val output = layout.buildDirectory.dir("generated/buildinfo")
    outputs.dir(output)
    doLast {
        val file = output.get().file("craftkit/gradle/BuildInfo.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            buildString {
                appendLine("package craftkit.gradle")
                appendLine()
                appendLine("/** Generated at build time. */")
                appendLine("internal object BuildInfo {")
                values.forEach { (k, v) -> appendLine("    const val $k = \"$v\"") }
                appendLine("}")
            },
        )
    }
}

sourceSets.main {
    kotlin.srcDir(generateBuildInfo)
}

spotless {
    kotlin { targetExclude("build/**") }
}
