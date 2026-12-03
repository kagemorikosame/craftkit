package craftkit.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.optional
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.file
import java.io.File

fun main(args: Array<String>) =
    CraftKitCommand()
        .subcommands(
            NewCommand(),
            CreateCommand(),
            DevCommand(),
            ServerCommand(),
            ReloadCommand(),
            ListCommand(),
            GradleTaskCommand("lint", "craftLint", "craftLintAll", "Static analysis (detekt / Checkstyle / SpotBugs)"),
            GradleTaskCommand("format", "craftFormat", "craftFormatAll", "Auto-format sources (Spotless)"),
            GradleTaskCommand("check", "craftCheck", "craftCheckAll", "Lint + format check + tests"),
            GradleTaskCommand("test", "test", "craftTestAll", "Unit tests"),
            GradleTaskCommand("build", "craftBuild", "craftBuildAll", "Quality gate + standalone plugin JAR(s) into dist/"),
            SmokeCommand(),
            DoctorCommand(),
        ).main(args)

class CraftKitCommand : CliktCommand(name = "craftkit") {
    private val version by option("--version", "-V", help = "Print the CraftKit version").flag()

    override val invokeWithoutSubcommand = true

    override fun help(context: Context) = "CraftKit - hot-reloadable Kotlin framework for Paper plugins"

    override fun run() {
        if (version) {
            echo("CraftKit ${Templates.craftkitVersion} (Minecraft ${Templates.minecraftVersion})")
        } else if (currentContext.invokedSubcommand == null) {
            echo(getFormattedHelp())
        }
    }
}

/** Base class turning [CliError] into a clean message. */
abstract class CraftKitSubcommand(
    name: String,
) : CliktCommand(name = name) {
    final override fun run() {
        try {
            execute()
        } catch (e: CliError) {
            echo("error: ${e.message}", err = true)
            throw ProgramResult(1)
        }
    }

    abstract fun execute()

    protected fun gradle(
        workspace: Workspace,
        vararg args: String,
    ) {
        val code = workspace.gradle(*args)
        if (code != 0) throw ProgramResult(code)
    }
}

class NewCommand : CraftKitSubcommand("new") {
    override fun help(context: Context) = "Create a new workspace (Gradle build, dev server, CI, quality settings)"

    private val name by argument(help = "Workspace directory name")
    private val packageName by option("--package", "-p", help = "Base package for modules").default("com.example")
    private val module by option("--module", "-m", help = "Id of the first module to create").default("hello")
    private val noModule by option("--no-module", help = "Do not create a first module").flag()
    private val lang by option("--lang", help = "Language of the first module").choice("kotlin", "java").default("kotlin")
    private val acceptEula by option("--accept-eula", help = "Accept the Minecraft EULA (https://aka.ms/MinecraftEULA)").flag()
    private val directory by option("--dir", help = "Parent directory").file(canBeFile = false).default(File("."))

    override fun execute() {
        val target = File(directory, name).absoluteFile.normalize()
        if (target.exists() && target.listFiles().orEmpty().isNotEmpty()) throw CliError("$target already exists and is not empty")
        Names.validatePackage(packageName)
        val eula = acceptEula || askEula()
        target.mkdirs()
        Templates.render(
            "workspace",
            target,
            mapOf(
                "workspaceName" to name,
                "craftkitVersion" to Templates.craftkitVersion,
                "minecraftVersion" to Templates.minecraftVersion,
                "acceptEula" to eula.toString(),
            ),
        )
        Templates.copyWrapper(target)
        echo("Created workspace $target")
        if (!noModule) {
            createModule(Workspace(target), Names.validateId(module), null, packageName, lang)
        }
        echo("")
        echo("Next steps:")
        echo("  cd ${target.name}")
        echo("  craftkit dev        # start the Paper dev server with hot reload")
        if (!eula) echo("  (set acceptEula.set(true) in build.gradle.kts after reading https://aka.ms/MinecraftEULA)")
    }

    private fun askEula(): Boolean {
        // Since JDK 22 System.console() is non-null even when stdin is redirected; only prompt on a terminal.
        if (System.console()?.isTerminal != true) return false
        echo("The development server needs the Minecraft EULA accepted: https://aka.ms/MinecraftEULA")
        print("Do you accept the Minecraft EULA? [y/N] ")
        return readlnOrNull()?.trim()?.lowercase() in setOf("y", "yes")
    }
}

class CreateCommand : CraftKitSubcommand("create") {
    override fun help(context: Context) = "Create a module (plugin) under projects/"

    private val id by argument(help = "Module id, e.g. economy or custom-items")
    private val displayName by option("--name", help = "Display / plugin name (default: PascalCase of the id)")
    private val packageName by option("--package", "-p", help = "Base package").default("com.example")
    private val lang by option("--lang", help = "Language").choice("kotlin", "java").default("kotlin")

    override fun execute() {
        createModule(Workspace.find(), Names.validateId(id), displayName, Names.validatePackage(packageName), lang)
    }
}

internal fun CraftKitSubcommand.createModule(
    workspace: Workspace,
    id: String,
    displayName: String?,
    basePackage: String,
    lang: String,
) {
    val dir = File(workspace.projectsDir, id)
    if (dir.exists()) throw CliError("projects/$id already exists")
    val name = displayName ?: Names.pascal(id)
    val pkg = "$basePackage.${Names.packageSegment(id)}"
    val className = "${Names.pascal(id)}Module"
    Templates.render(
        "module-$lang",
        dir,
        mapOf(
            "id" to id,
            "name" to name,
            "package" to pkg,
            "packagePath" to pkg.replace('.', '/'),
            "className" to className,
            "craftkitVersion" to Templates.craftkitVersion,
        ),
    )
    echo("Created module '$id' ($lang) in ${dir.relativeTo(workspace.root).invariantSeparatorsPath} - main class $pkg.$className")
}

class DevCommand : CraftKitSubcommand("dev") {
    override fun help(context: Context) = "Start the dev server with CraftKit-DevHost; code changes are compiled and hot reloaded"

    private val noWatch by option("--no-watch", help = "Do not start the file watcher").flag()

    override fun execute() {
        val args = mutableListOf("craftDev", "--console=plain")
        if (noWatch) args += "-PcraftkitNoWatch=true"
        gradle(Workspace.find(), *args.toTypedArray())
    }
}

class ServerCommand : CraftKitSubcommand("server") {
    override fun help(context: Context) = "Deploy modules and start the dev server without the watcher"

    override fun execute() = gradle(Workspace.find(), "craftServer", "--console=plain")
}

class ReloadCommand : CraftKitSubcommand("reload") {
    override fun help(context: Context) = "Rebuild a module and force DevHost to reload it (server must be running)"

    private val id by argument(help = "Module id, or 'all'")

    override fun execute() {
        val workspace = Workspace.find()
        if (id == "all") {
            gradle(
                workspace,
                *workspace
                    .modules()
                    .keys
                    .map { "${workspace.projectPath(it)}:craftReload" }
                    .toTypedArray(),
            )
        } else {
            gradle(workspace, "${workspace.projectPath(id)}:craftReload")
        }
    }
}

class ListCommand : CraftKitSubcommand("list") {
    override fun help(context: Context) = "List modules of the workspace"

    override fun execute() {
        val workspace = Workspace.find()
        val modules = workspace.modules()
        if (modules.isEmpty()) echo("No modules yet. Create one with `craftkit create <id>`.")
        modules.forEach { (id, dir) -> echo("$id\t${dir.relativeTo(workspace.root).invariantSeparatorsPath}") }
    }
}

/** lint / format / check / test / build: one module or all of them. */
class GradleTaskCommand(
    name: String,
    private val moduleTask: String,
    private val allTask: String,
    private val text: String,
) : CraftKitSubcommand(name) {
    override fun help(context: Context) = "$text (all modules when no id is given)"

    private val id by argument(help = "Module id").optional()

    override fun execute() {
        val workspace = Workspace.find()
        val target = id
        if (target == null) gradle(workspace, allTask) else gradle(workspace, "${workspace.projectPath(target)}:$moduleTask")
    }
}

class SmokeCommand : CraftKitSubcommand("smoke") {
    override fun help(context: Context) = "Boot a real Paper server with all built JARs (no DevHost) and verify they enable"

    override fun execute() = gradle(Workspace.find(), "craftSmokeTest")
}

class DoctorCommand : CraftKitSubcommand("doctor") {
    override fun help(context: Context) = "Check the local environment"

    override fun execute() {
        val javaVersion = Runtime.version().feature()
        echo("CraftKit CLI     ${Templates.craftkitVersion}")
        echo("Java             ${System.getProperty("java.version")} ${if (javaVersion >= 25) "OK" else "NG (25+ required)"}")
        val m2 =
            File(
                System.getProperty("user.home"),
                ".m2/repository/io/github/kagemorikosame/craftkit/sdk/${Templates.craftkitVersion}",
            )
        echo("CraftKit in ~/.m2 ${if (m2.isDirectory) "OK" else "missing - run ./gradlew publishToMavenLocal in the CraftKit repository"}")
        val workspace = runCatching { Workspace.find() }.getOrNull()
        echo("Workspace        ${workspace?.root ?: "(not inside a workspace)"}")
        workspace?.let { echo("Modules          ${it.modules().keys.joinToString().ifEmpty { "-" }}") }
        if (javaVersion < 25) throw ProgramResult(1)
    }
}
