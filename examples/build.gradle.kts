plugins {
    id("io.github.kagemorikosame.craftkit.workspace")
}

craftkitWorkspace {
    minecraftVersion.set("1.21.11")
    // The dev server requires accepting the Minecraft EULA: https://aka.ms/MinecraftEULA
    // Pass -PcraftkitAcceptEula=true or set this to true after reading it.
    acceptEula.set(false)
}
