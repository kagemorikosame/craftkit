// Convention for the CraftKit Gradle plugin module (plain Kotlin + Gradle's implicit-receiver SAM types).
plugins {
    id("craftkit.kotlin-base")
    id("org.jetbrains.kotlin.plugin.sam.with.receiver")
}

samWithReceiver {
    annotation("org.gradle.api.HasImplicitReceiver")
}
