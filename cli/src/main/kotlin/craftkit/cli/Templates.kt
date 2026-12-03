package craftkit.cli

import java.io.File
import java.util.Properties

/** Renders the templates bundled in the CLI JAR (see `templates/` in the CraftKit repository). */
object Templates {
    private const val ROOT = "craftkit-templates"

    private val index: List<String> by lazy {
        resource("index.txt").lines().filter { it.isNotBlank() }
    }

    val versions: Properties by lazy {
        Properties().apply { load(resource("versions.properties").reader()) }
    }

    val craftkitVersion: String get() = versions.getProperty("craftkit")
    val minecraftVersion: String get() = versions.getProperty("minecraft")

    private fun resource(path: String): String =
        Templates::class.java.getResourceAsStream("/$ROOT/$path")?.use { it.reader(Charsets.UTF_8).readText() }
            ?: error("Template resource $path missing from the CLI")

    private fun bytes(path: String): ByteArray =
        Templates::class.java.getResourceAsStream("/$ROOT/$path")?.use { it.readBytes() }
            ?: error("Template resource $path missing from the CLI")

    /** Copies template [name] into [target], replacing `{{key}}` in content and `__key__` in paths. */
    fun render(
        name: String,
        target: File,
        values: Map<String, String>,
    ): List<File> {
        val prefix = "$name/"
        val written = ArrayList<File>()
        for (entry in index.filter { it.startsWith(prefix) }) {
            var relative = entry.removePrefix(prefix)
            values.forEach { (k, v) -> relative = relative.replace("__${k}__", v) }
            relative = relative.removeSuffix(".tmpl")
            if (relative == "gitignore" || relative == "gitattributes") relative = ".$relative"
            val out = File(target, relative)
            out.parentFile.mkdirs()
            if (isText(entry)) {
                var text = resource(entry)
                values.forEach { (k, v) -> text = text.replace("{{$k}}", v) }
                out.writeText(text, Charsets.UTF_8)
            } else {
                out.writeBytes(bytes(entry))
            }
            written += out
        }
        return written
    }

    /** Copies the Gradle wrapper (gradlew, gradlew.bat, gradle/wrapper/ *). */
    fun copyWrapper(target: File) {
        for (entry in index.filter { it.startsWith("wrapper/") }) {
            val out = File(target, entry.removePrefix("wrapper/"))
            out.parentFile.mkdirs()
            out.writeBytes(bytes(entry))
            if (out.name == "gradlew") out.setExecutable(true)
        }
    }

    private fun isText(path: String) = !path.endsWith(".jar")
}
