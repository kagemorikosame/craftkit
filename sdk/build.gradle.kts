plugins {
    id("craftkit.kotlin")
}

description = "CraftKit Kotlin SDK: concise DSL for events, commands, tasks, coroutines and services."

dependencies {
    api(project(":api"))
    api(libs.kotlinx.coroutines.core)
    compileOnly(libs.paper.api)

    testImplementation(project(":runtime"))
    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}
