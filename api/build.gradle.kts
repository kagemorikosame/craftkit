plugins {
    id("craftkit.java")
}

description = "Stable, Java-compatible public API and extension SPI of CraftKit."

dependencies {
    compileOnly(libs.paper.api)
    testImplementation(libs.paper.api)
}
