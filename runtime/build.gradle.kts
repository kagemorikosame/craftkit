plugins {
    id("craftkit.kotlin")
}

description = "Shared CraftKit runtime: lifecycle, resource scopes, registries (used by DevHost and standalone JARs)."

dependencies {
    api(project(":api"))
    compileOnly(libs.paper.api)

    testImplementation(libs.paper.api)
    testImplementation(libs.mockbukkit)
}

dependencies {
    testImplementation(project(":testing"))
}
