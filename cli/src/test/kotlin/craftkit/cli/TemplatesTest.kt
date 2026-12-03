package craftkit.cli

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TemplatesTest {
    @Test
    fun `workspace and module templates render without leftover placeholders`() {
        val dir = Files.createTempDirectory("craftkit-cli").toFile()
        try {
            Templates.render(
                "workspace",
                dir,
                mapOf("workspaceName" to "demo", "craftkitVersion" to "1.0", "minecraftVersion" to "1.21.11", "acceptEula" to "false"),
            )
            Templates.copyWrapper(dir)
            val module = dir.resolve("projects/shop")
            Templates.render(
                "module-kotlin",
                module,
                mapOf(
                    "id" to "shop",
                    "name" to "Shop",
                    "package" to "com.example.shop",
                    "packagePath" to "com/example/shop",
                    "className" to "ShopModule",
                    "craftkitVersion" to "1.0",
                ),
            )
            assertTrue(dir.resolve("settings.gradle.kts").isFile)
            assertTrue(dir.resolve(".gitignore").isFile)
            assertTrue(dir.resolve("gradle/wrapper/gradle-wrapper.jar").isFile)
            assertTrue(module.resolve("src/main/kotlin/com/example/shop/ShopModule.kt").isFile)
            dir.walkTopDown().filter { it.isFile && !it.name.endsWith(".jar") }.forEach { file ->
                assertFalse(file.readText().contains("{{"), "placeholder left in $file")
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
