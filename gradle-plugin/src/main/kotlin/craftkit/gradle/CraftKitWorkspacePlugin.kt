package craftkit.gradle

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import xyz.jpenilla.runpaper.task.RunServer
import java.io.File
import java.util.concurrent.TimeUnit

/** `craftkitWorkspace { }` in the root build script. */
abstract class CraftKitWorkspaceExtension {
    /** Minecraft / Paper version of the development server. */
    abstract val minecraftVersion: Property<String>

    /** Development server directory. */
    abstract val serverDirectory: DirectoryProperty

    /** Set to true to accept the Minecraft EULA (https://aka.ms/MinecraftEULA) for the dev server. */
    abstract val acceptEula: Property<Boolean>

    /** Extra JVM arguments for the development server. */
    abstract val jvmArgs: ListProperty<String>

    /** Start the Gradle watcher (`craftDeployAll --continuous`) together with `craftDev`. */
    abstract val watch: Property<Boolean>
}

/** Keeps the continuous-build watcher process alive for the duration of `craftDev` and kills it afterwards. */
abstract class WatcherService :
    BuildService<BuildServiceParameters.None>,
    AutoCloseable {
    private var process: Process? = null

    fun start(
        rootDir: File,
        args: List<String>,
    ) {
        if (process?.isAlive == true) return
        val windows = System.getProperty("os.name").lowercase().contains("win")
        val wrapper = File(rootDir, if (windows) "gradlew.bat" else "gradlew")
        val command =
            if (wrapper.isFile) {
                if (windows) listOf("cmd", "/c", wrapper.absolutePath) else listOf(wrapper.absolutePath)
            } else {
                listOf(if (windows) "gradle.bat" else "gradle")
            }
        process =
            ProcessBuilder(command + args)
                .directory(rootDir)
                .redirectOutput(ProcessBuilder.Redirect.INHERIT)
                .redirectError(ProcessBuilder.Redirect.INHERIT)
                .redirectInput(ProcessBuilder.Redirect.PIPE)
                .start()
    }

    override fun close() {
        val running = process ?: return
        process = null
        running.toHandle().descendants().forEach { it.destroy() }
        running.destroy()
        if (!running.waitFor(10, TimeUnit.SECONDS)) {
            running.toHandle().descendants().forEach { it.destroyForcibly() }
            running.destroyForcibly()
        }
    }
}

/**
 * `id("io.github.kagemorikosame.craftkit.workspace")` - root project of a CraftKit workspace.
 *
 * - `craftDev`        deploy all modules, start the watcher and run the Paper dev server with DevHost
 * - `craftServer`     run the dev server only
 * - `craftDeployAll`  deploy every module (use with `--continuous` for hot reload)
 * - `craftBuildAll`   quality gate + standalone JARs for every module into `dist/`
 * - `craftCheckAll`, `craftLintAll`, `craftFormatAll`, `craftTestAll`
 * - `craftSmokeTest`  boot a real Paper server with every `dist/` JAR (no DevHost) and verify they enable
 */
class CraftKitWorkspacePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        require(project == project.rootProject) { "craftkit.workspace must be applied to the root project" }
        project.pluginManager.apply("xyz.jpenilla.run-paper")

        val extension = project.extensions.create("craftkitWorkspace", CraftKitWorkspaceExtension::class.java)
        extension.minecraftVersion.convention(BuildInfo.MINECRAFT)
        extension.serverDirectory.convention(
            project.providers
                .gradleProperty("craftkit.serverDir")
                .map { project.layout.projectDirectory.dir(it) }
                .orElse(project.layout.projectDirectory.dir("server")),
        )
        extension.acceptEula.convention(false)
        val eulaProperty =
            project.providers
                .gradleProperty("craftkitAcceptEula")
                .map { it.toBoolean() }
                .orElse(false)
        val eulaAccepted = extension.acceptEula.zip(eulaProperty) { a, b -> a || b }
        extension.jvmArgs.convention(listOf("-Xms1G", "-Xmx2G"))
        extension.watch.convention(
            project.providers
                .gradleProperty("craftkitNoWatch")
                .map { !it.toBoolean() }
                .orElse(true),
        )

        val devHost =
            project.configurations.create("craftkitDevHost") {
                isCanBeConsumed = false
                isCanBeResolved = true
                isTransitive = false
                description = "CraftKit-DevHost plugin JAR used by the development server"
            }
        project.dependencies.add(devHost.name, "${BuildInfo.GROUP}:dev-host:${BuildInfo.VERSION}")

        val group = "craftkit"

        fun aggregate(
            name: String,
            moduleTask: String,
            text: String,
        ) = project.tasks.register(name) {
            this.group = group
            description = text
            dependsOn(
                project.provider {
                    project.subprojects
                        .filter { it.pluginManager.hasPlugin(CraftKitModulePlugin.PLUGIN_ID) }
                        .map { "${it.path}:$moduleTask" }
                },
            )
        }

        val deployAll = aggregate("craftDeployAll", "craftDeploy", "Deploys every module to the development server")
        val buildAll = aggregate("craftBuildAll", "craftBuild", "Quality gate + standalone JAR for every module (dist/)")
        aggregate("craftCheckAll", "craftCheck", "Lint, format check and tests for every module")
        aggregate("craftLintAll", "craftLint", "Static analysis for every module")
        aggregate("craftFormatAll", "craftFormat", "Formats every module")
        aggregate("craftTestAll", "test", "Unit tests for every module")

        val watcher = project.gradle.sharedServices.registerIfAbsent("craftkitWatcher", WatcherService::class.java) {}
        val rootDir = project.rootDir
        val eulaCheck = { accept: Boolean, dir: File ->
            val eula = File(dir, "eula.txt")
            if (accept) {
                dir.mkdirs()
                if (!eula.isFile || !eula.readText().contains("eula=true")) eula.writeText("eula=true\n")
            } else if (!eula.isFile || !eula.readText().contains("eula=true")) {
                throw GradleException(
                    "The Minecraft EULA (https://aka.ms/MinecraftEULA) must be accepted before starting the dev server.\n" +
                        "Set `craftkitWorkspace { acceptEula.set(true) }` in build.gradle.kts or write eula=true to ${eula.path}.",
                )
            }
        }

        fun RunServer.configureDevServer() {
            this.group = group
            minecraftVersion(extension.minecraftVersion.get())
            runDirectory.set(extension.serverDirectory)
            pluginJars.from(devHost)
            jvmArgs(extension.jvmArgs.get())
            val accept = eulaAccepted
            val serverDir = extension.serverDirectory
            doFirst { eulaCheck(accept.get(), serverDir.get().asFile) }
        }

        project.tasks.named("runServer", RunServer::class.java) {
            configureDevServer()
            description = "Runs the Paper development server with CraftKit-DevHost"
        }
        project.tasks.register("craftServer") {
            this.group = group
            description = "Deploys all modules and runs the development server"
            dependsOn(deployAll)
            finalizedBy("runServer")
        }

        project.tasks.register("craftDev", RunServer::class.java) {
            configureDevServer()
            description = "Development mode: deploy, watch sources (continuous build) and run the server with hot reload"
            dependsOn(deployAll)
            usesService(watcher)
            val watch = extension.watch
            doFirst {
                if (watch.get()) {
                    logger.lifecycle("CraftKit: starting watcher (craftDeployAll --continuous); edit code and it is hot reloaded")
                    watcher.get().start(rootDir, listOf("craftDeployAll", "--continuous", "--quiet"))
                }
            }
            doLast { watcher.get().close() }
        }

        registerSmokeTest(project, extension, buildAll, eulaAccepted)
    }

    private fun registerSmokeTest(
        project: Project,
        extension: CraftKitWorkspaceExtension,
        buildAll: org.gradle.api.tasks.TaskProvider<org.gradle.api.Task>,
        eulaAccepted: org.gradle.api.provider.Provider<Boolean>,
    ) {
        val smokeDir = project.layout.buildDirectory.dir("craftkit/smoke-server")
        val resultDir = project.layout.buildDirectory.dir("craftkit/smoke-results")
        project.tasks.register("craftSmokeTest", RunServer::class.java) {
            group = "craftkit"
            description = "Boots a real Paper server with every standalone JAR (no DevHost) and verifies that all modules enable"
            dependsOn(buildAll)
            minecraftVersion(extension.minecraftVersion.get())
            runDirectory.set(smokeDir)
            val modules =
                project.provider {
                    project.subprojects
                        .filter { it.pluginManager.hasPlugin(CraftKitModulePlugin.PLUGIN_ID) }
                        .map { Descriptor.read(it.file("craftkit.yml")) }
                        .filter { it.standalone }
                }
            pluginJars.from(
                project.provider {
                    project.subprojects
                        .filter { it.pluginManager.hasPlugin(CraftKitModulePlugin.PLUGIN_ID) }
                        .map { it.tasks.named("shadowJar") }
                },
            )
            args("nogui")
            jvmArgs("-Xmx2G")
            systemProperty("craftkit.smokeTest", resultDir.get().asFile.absolutePath)
            systemProperty("craftkit.smokeTest.shutdown", "true")
            standardInput = java.io.ByteArrayInputStream(ByteArray(0))
            val results = resultDir
            val accept = eulaAccepted
            val serverDir = smokeDir
            doFirst {
                if (!accept.get()) {
                    throw GradleException("craftSmokeTest starts a Minecraft server; set craftkitWorkspace { acceptEula.set(true) } first.")
                }
                serverDir.get().asFile.mkdirs()
                File(serverDir.get().asFile, "eula.txt").writeText("eula=true\n")
                results.get().asFile.deleteRecursively()
            }
            doLast {
                val dir = results.get().asFile
                val failed = modules.get().filter { !File(dir, "${it.id}.ok").isFile }
                if (failed.isNotEmpty()) {
                    val details =
                        failed.joinToString("\n") { d ->
                            val reason = File(dir, "${d.id}.failed").takeIf { it.isFile }?.readText() ?: "did not report (see server log)"
                            " - ${d.id}: $reason"
                        }
                    throw GradleException("Smoke test failed:\n$details")
                }
                logger.lifecycle("CraftKit: smoke test passed for ${modules.get().joinToString { it.id }}")
            }
        }
    }
}
