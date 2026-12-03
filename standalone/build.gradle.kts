plugins {
    id("craftkit.kotlin")
}

description = "Standalone bootstrap: runs a CraftKit module as an ordinary Paper plugin (no DevHost)."

dependencies {
    api(project(":runtime"))
    compileOnly(libs.paper.api)
}
