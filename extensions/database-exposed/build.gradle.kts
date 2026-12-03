plugins {
    id("craftkit.kotlin")
}

description = "CraftKit extension: JetBrains Exposed on top of the CraftKit database extension."

dependencies {
    api(project(":extensions:extension-database"))
    api(libs.exposed.core)
    api(libs.exposed.jdbc)
    compileOnly(libs.paper.api)

    testImplementation(project(":testing"))
    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
    testImplementation(libs.h2)
}
