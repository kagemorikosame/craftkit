plugins {
    id("craftkit.kotlin")
}

// The serialization compiler plugin is on the build-logic class path (needed for @Serializable in tests).
apply(plugin = "org.jetbrains.kotlin.plugin.serialization")

description = "CraftKit extension: YAML configuration files and typed (kotlinx.serialization) config."

dependencies {
    api(project(":api"))
    api(libs.kotlinx.serialization.json)
    compileOnly(libs.paper.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
