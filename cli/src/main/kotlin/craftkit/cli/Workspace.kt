package craftkit.cli

import java.io.File

/** A CraftKit workspace on disk (directory with a settings file applying the CraftKit settings plugin). */
class Workspace(
    val root: File,
) {
    val projectsDir: File get() = File(root, "projects")

    /** Module ids -> directories. */
    fun modules(): Map<String, File> =
        projectsDir
            .listFiles()
            .orEmpty()
            .filter { File(it, "craftkit.yml").isFile }
            .associateBy { dir -> readId(File(dir, "craftkit.yml")) ?: dir.name }
            .toSortedMap()

    /** Gradle project path of a module. */
    fun projectPath(id: String): String {
        val dir = modules()[id] ?: throw CliError("Unknown module '$id'. Known: ${modules().keys.joinToString().ifEmpty { "(none)" }}")
        return ":projects:${dir.name}"
    }

    /** Runs the Gradle wrapper with inherited IO and returns its exit code. */
    fun gradle(vararg args: String): Int {
        val windows = System.getProperty("os.name").lowercase().contains("win")
        val wrapper = File(root, if (windows) "gradlew.bat" else "gradlew")
        if (!wrapper.isFile) throw CliError("Gradle wrapper not found in $root")
        val command = (if (windows) listOf("cmd", "/c", wrapper.absolutePath) else listOf(wrapper.absolutePath)) + args
        return ProcessBuilder(command)
            .directory(root)
            .inheritIO()
            .start()
            .waitFor()
    }

    companion object {
        /** Finds the workspace containing [start] (walking up). */
        fun find(start: File = File(".").absoluteFile): Workspace {
            var dir: File? = start.canonicalFile
            while (dir != null) {
                val settings = File(dir, "settings.gradle.kts")
                if (settings.isFile && settings.readText().contains("craftkit.settings")) return Workspace(dir)
                dir = dir.parentFile
            }
            throw CliError(
                "Not inside a CraftKit workspace (no settings.gradle.kts applying craftkit.settings). Run `craftkit new <name>` first.",
            )
        }

        private fun readId(file: File): String? =
            file
                .readLines()
                .firstOrNull { it.trimStart().startsWith("id:") }
                ?.substringAfter("id:")
                ?.trim()
                ?.trim('"', '\'')
    }
}

/** Error shown to the user without a stack trace. */
class CliError(
    message: String,
) : RuntimeException(message)
