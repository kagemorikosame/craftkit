package craftkit.gradle

import com.diffplug.gradle.spotless.SpotlessExtension
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar
import com.github.spotbugs.snom.SpotBugsExtension
import dev.detekt.gradle.extensions.DetektExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DuplicatesStrategy
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.plugins.quality.CheckstyleExtension
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/**
 * `id("io.github.kagemorikosame.craftkit")` - applied to every module project (`projects/<id>`).
 *
 * Tasks:
 * - `craftDevJar`   module JAR for DevHost (shared libraries excluded)
 * - `craftDeploy`   copy the dev JAR into the dev server (DevHost hot reloads it)
 * - `craftReload`   deploy + force reload
 * - `shadowJar`     standalone Paper plugin JAR (runtime bundled & relocated)
 * - `craftBuild`    quality gate + standalone JAR, copied to `dist/`
 * - `craftLint`, `craftFormat`, `craftFormatCheck`, `craftCheck`
 */
class CraftKitModulePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val descriptorFile = project.file("craftkit.yml")
        val descriptor = Descriptor.read(descriptorFile)
        if (project.version == Project.DEFAULT_VERSION && descriptor.version != null) project.version = descriptor.version

        project.pluginManager.apply("java-library")
        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        project.pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
        project.pluginManager.apply("com.gradleup.shadow")

        val root = project.rootProject.layout.projectDirectory
        val extension = project.extensions.create("craftkit", CraftKitExtension::class.java)
        extension.paperVersion.convention(BuildInfo.PAPER_API)
        extension.relocationPrefix.convention("${descriptor.basePackage}.shaded")
        extension.relocateKotlin.convention(true)
        extension.serverDirectory.convention(
            project.providers
                .gradleProperty("craftkit.serverDir")
                .map { root.dir(it) }
                .orElse(root.dir("server")),
        )
        extension.distDirectory.convention(root.dir("dist"))

        configureCompilers(project)
        configureDependencies(project, extension, descriptor)
        configureQuality(project, descriptor)
        configureTasks(project, extension, descriptor, descriptorFile)
    }

    private fun configureCompilers(project: Project) {
        project.extensions.configure(JavaPluginExtension::class.java) {
            sourceCompatibility = JavaVersion.VERSION_21
            targetCompatibility = JavaVersion.VERSION_21
        }
        project.tasks.withType(JavaCompile::class.java).configureEach {
            options.release.set(21)
            options.encoding = "UTF-8"
        }
        project.extensions.configure(KotlinJvmProjectExtension::class.java) {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_21)
        }
        project.tasks.withType(Test::class.java).configureEach { useJUnitPlatform() }
    }

    private fun configureDependencies(
        project: Project,
        extension: CraftKitExtension,
        descriptor: Descriptor,
    ) {
        val deps = project.dependencies
        val g = BuildInfo.GROUP
        val v = BuildInfo.VERSION
        deps.addProvider("compileOnly", extension.paperVersion.map { "io.papermc.paper:paper-api:$it" })
        deps.addProvider("testImplementation", extension.paperVersion.map { "io.papermc.paper:paper-api:$it" })
        deps.add("implementation", "$g:sdk:$v")
        deps.add("testImplementation", "$g:testing:$v")
        deps.add("testImplementation", deps.platform("org.junit:junit-bom:${BuildInfo.JUNIT}"))
        deps.add("testImplementation", "org.junit.jupiter:junit-jupiter")
        deps.add("testImplementation", "org.jetbrains.kotlin:kotlin-test-junit5")
        deps.add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher")

        // Other CraftKit modules: compile against their contracts, never bundle them.
        val modulePaths = moduleProjects(project)
        for (id in descriptor.requiredModules + descriptor.optionalModules) {
            val path = modulePaths[id]
            if (path == null) {
                project.logger.warn("CraftKit: module dependency '$id' of '${descriptor.id}' is not a project in this build")
                continue
            }
            deps.add("compileOnly", deps.project(mapOf("path" to path)))
            deps.add("testImplementation", deps.project(mapOf("path" to path)))
        }

        project.configurations.create(STANDALONE_CONFIGURATION) {
            isCanBeConsumed = false
            isCanBeResolved = true
            description = "CraftKit standalone bootstrap bundled into the distributable JAR"
        }
        deps.add(STANDALONE_CONFIGURATION, "$g:standalone:$v")
    }

    private fun configureQuality(
        project: Project,
        descriptor: Descriptor,
    ) {
        val root = project.rootProject.layout.projectDirectory
        val hasJava = project.file("src/main/java").isDirectory || project.file("src/test/java").isDirectory
        val quality = descriptor.quality

        if (quality.formatEnabled) {
            project.pluginManager.apply("com.diffplug.spotless")
            project.extensions.configure(SpotlessExtension::class.java) {
                // Same result on Windows, macOS and Linux (CI).
                lineEndings = com.diffplug.spotless.LineEnding.UNIX
                kotlin {
                    target("src/**/*.kt")
                    ktlint(BuildInfo.KTLINT)
                }
                kotlinGradle {
                    target("*.gradle.kts")
                    ktlint(BuildInfo.KTLINT)
                }
                if (hasJava) {
                    java {
                        target("src/**/*.java")
                        googleJavaFormat(BuildInfo.GOOGLE_JAVA_FORMAT)
                    }
                }
            }
        }
        if (quality.lintEnabled) {
            project.pluginManager.apply("dev.detekt")
            project.extensions.configure(DetektExtension::class.java) {
                buildUponDefaultConfig.set(true)
                val custom = root.file("config/detekt/detekt.yml").asFile
                if (custom.isFile) config.setFrom(custom)
                ignoreFailures.set(!quality.lintFailOnBuild)
            }
            if (hasJava) {
                project.pluginManager.apply("checkstyle")
                project.extensions.configure(CheckstyleExtension::class.java) {
                    toolVersion = BuildInfo.CHECKSTYLE
                    val custom = root.file("config/checkstyle/checkstyle.xml").asFile
                    if (custom.isFile) configFile = custom else config = project.resources.text.fromString(DEFAULT_CHECKSTYLE)
                    isIgnoreFailures = !quality.lintFailOnBuild
                }
                project.pluginManager.apply("com.github.spotbugs")
                project.extensions.configure(SpotBugsExtension::class.java) {
                    toolVersion.set(BuildInfo.SPOTBUGS)
                    ignoreFailures.set(!quality.lintFailOnBuild)
                }
            }
        }
        if (!quality.testEnabled) {
            project.tasks.withType(Test::class.java).configureEach { enabled = false }
        }
    }

    private fun configureTasks(
        project: Project,
        extension: CraftKitExtension,
        descriptor: Descriptor,
        moduleDescriptor: java.io.File,
    ) {
        val group = GROUP
        val build = project.layout.buildDirectory
        val metadata =
            project.tasks.register("craftkitMetadata", GenerateMetadataTask::class.java) {
                this.group = group
                description = "Generates craftkit.yml and plugin.yml"
                descriptorFile.set(moduleDescriptor)
                moduleVersion.set(project.provider { project.version.toString() })
                bootstrapClass.set(extension.relocationPrefix.map { "$it.craftkit.standalone.CraftKitBootstrapPlugin" })
                moduleNames.set(project.provider { moduleNames(project, descriptor) })
                devOutput.set(build.dir("generated/craftkit/dev"))
                standaloneOutput.set(build.dir("generated/craftkit/standalone"))
            }

        val (devJar, deploy) = registerDevTasks(project, extension, descriptor, metadata)
        val shadow = configureStandaloneJar(project, extension, descriptor, metadata)
        registerQualityAndBuildTasks(project, extension, descriptor, shadow, devJar, deploy)
    }

    private fun registerDevTasks(
        project: Project,
        extension: CraftKitExtension,
        descriptor: Descriptor,
        metadata: TaskProvider<GenerateMetadataTask>,
    ): Pair<TaskProvider<ShadowJar>, TaskProvider<DeployModuleTask>> {
        val tasks = project.tasks
        val group = GROUP
        val build = project.layout.buildDirectory
        val main = project.extensions.getByType(SourceSetContainer::class.java).getByName("main")

        // Lets ModuleTestHarness find craftkit.yml (id, preserve-state, ...) in unit tests.
        project.dependencies.add(
            "testRuntimeOnly",
            project.files(metadata.flatMap { it.devOutput }).builtBy(metadata),
        )

        val devJar =
            tasks.register("craftDevJar", ShadowJar::class.java) {
                this.group = group
                description = "Builds the hot-reloadable module JAR for CraftKit-DevHost"
                from(main.output)
                from(metadata.flatMap { it.devOutput })
                configurations.set(listOf(project.configurations.getByName("runtimeClasspath")))
                dependencies {
                    SHARED_DEPENDENCIES.forEach { exclude(dependency(it)) }
                }
                mergeServiceFiles()
                // Shadow 9 drops duplicate entries before transformers run unless they are INCLUDEd:
                // without this only one extension would be listed in META-INF/services.
                filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
                exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class", "META-INF/versions/*/module-info.class")
                destinationDirectory.set(build.dir("craftkit/dev"))
                archiveFileName.set("${descriptor.id}.jar")
                exclude("META-INF/*.kotlin_module")
            }

        val deploy =
            tasks.register("craftDeploy", DeployModuleTask::class.java) {
                this.group = group
                description = "Deploys the module to the development server (DevHost reloads it)"
                moduleJar.set(devJar.flatMap { it.archiveFile })
                moduleId.set(descriptor.id)
                serverDirectory.set(extension.serverDirectory)
            }

        tasks.register("craftReload", TriggerReloadTask::class.java) {
            this.group = group
            description = "Deploys and forces DevHost to reload this module"
            dependsOn(deploy)
            moduleId.set(descriptor.id)
            serverDirectory.set(extension.serverDirectory)
        }
        return devJar to deploy
    }

    private fun configureStandaloneJar(
        project: Project,
        extension: CraftKitExtension,
        descriptor: Descriptor,
        metadata: TaskProvider<GenerateMetadataTask>,
    ): TaskProvider<ShadowJar> {
        val tasks = project.tasks
        val group = GROUP
        val standaloneConfiguration = project.configurations.getByName(STANDALONE_CONFIGURATION)
        val shadow =
            tasks.named("shadowJar", ShadowJar::class.java) {
                this.group = group
                description = "Builds the standalone Paper plugin JAR (no DevHost required)"
                from(metadata.flatMap { it.standaloneOutput })
                configurations.set(
                    listOf(project.configurations.getByName("runtimeClasspath"), standaloneConfiguration),
                )
                dependencies { exclude(dependency("io.papermc.paper:.*:.*")) }
                mergeServiceFiles()
                // Shadow 9 drops duplicate entries before transformers run unless they are INCLUDEd:
                // without this only one extension would be listed in META-INF/services.
                filesMatching("META-INF/services/**") { duplicatesStrategy = DuplicatesStrategy.INCLUDE }
                exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "module-info.class", "META-INF/versions/*/module-info.class")
                exclude("META-INF/maven/**", "META-INF/*.kotlin_module")
                val prefix = extension.relocationPrefix.get()
                // Package-precise patterns: a bare "craftkit" pattern would also rewrite the craftkit.yml resource.
                CRAFTKIT_PACKAGES.forEach { pkg -> relocate(pkg, "$prefix.$pkg") }
                if (extension.relocateKotlin.get()) {
                    relocate("kotlin", "$prefix.kotlin")
                    relocate("kotlinx", "$prefix.kotlinx")
                    relocate("org.intellij.lang.annotations", "$prefix.annotations.intellij")
                    relocate("org.jetbrains.annotations", "$prefix.annotations.jetbrains")
                }
                extension.relocations.get().forEach { pkg -> relocate(pkg, "$prefix.libs.$pkg") }
                archiveBaseName.set(descriptor.name)
                archiveClassifier.set("")
                archiveVersion.set("")
            }
        tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME) { dependsOn(shadow) }
        return shadow
    }

    private fun registerQualityAndBuildTasks(
        project: Project,
        extension: CraftKitExtension,
        descriptor: Descriptor,
        shadow: TaskProvider<ShadowJar>,
        devJar: TaskProvider<ShadowJar>,
        deploy: TaskProvider<DeployModuleTask>,
    ) {
        val tasks = project.tasks
        val group = GROUP

        // Quality tasks (names stay stable even when a tool is disabled).
        val lint =
            tasks.register("craftLint") {
                this.group = group
                description = "Runs static analysis (detekt; Checkstyle/SpotBugs for Java)"
                dependsOn(tasks.matching { it.name == "detekt" || it.name == "checkstyleMain" || it.name == "spotbugsMain" })
            }
        tasks.register("craftFormat") {
            this.group = group
            description = "Formats sources (spotlessApply)"
            dependsOn(tasks.matching { it.name == "spotlessApply" })
        }
        val formatCheck =
            tasks.register("craftFormatCheck") {
                this.group = group
                description = "Verifies formatting (spotlessCheck)"
                dependsOn(tasks.matching { it.name == "spotlessCheck" })
            }
        tasks.register("craftCheck") {
            this.group = group
            description = "Lint + format check + tests"
            dependsOn(lint, formatCheck, "test")
        }

        val quality = descriptor.quality
        val buildTask =
            tasks.register("craftBuild", Copy::class.java) {
                this.group = group
                description = "Runs the quality gate and copies the standalone plugin JAR to dist/"
                from(shadow.flatMap { it.archiveFile })
                into(extension.distDirectory)
                if (quality.lintEnabled && quality.lintFailOnBuild) dependsOn(lint)
                if (quality.formatEnabled && quality.formatCheckOnBuild) dependsOn(formatCheck)
                if (quality.testEnabled && quality.testOnBuild) dependsOn("test")
                doLast { logger.lifecycle("CraftKit: ${descriptor.name}.jar -> ${extension.distDirectory.get().asFile}") }
            }
        if (!descriptor.standalone) buildTask.configure { enabled = false }

        // Optional work during development.
        if (quality.formatEnabled && quality.formatOnSave) {
            devJar.configure { dependsOn("spotlessApply") }
            tasks.matching { it.name.startsWith("compile") }.configureEach { mustRunAfter("spotlessApply") }
        }
        if (quality.lintEnabled && quality.lintOnSave) deploy.configure { finalizedBy(lint) }
    }

    companion object {
        const val PLUGIN_ID = "io.github.kagemorikosame.craftkit"
        const val GROUP = "craftkit"
        const val STANDALONE_CONFIGURATION = "craftkitStandalone"

        /** CraftKit packages bundled (and relocated) into standalone JARs. */
        val CRAFTKIT_PACKAGES = listOf("craftkit.api", "craftkit.runtime", "craftkit.sdk", "craftkit.standalone", "craftkit.extension")

        /** Provided by CraftKit-DevHost at runtime, so excluded from dev JARs. */
        val SHARED_DEPENDENCIES =
            listOf(
                "${BuildInfo.GROUP}:api:.*",
                "${BuildInfo.GROUP}:runtime:.*",
                "${BuildInfo.GROUP}:sdk:.*",
                "org.jetbrains.kotlin:.*:.*",
                "org.jetbrains.kotlinx:kotlinx-coroutines-.*:.*",
                "org.jetbrains.kotlinx:kotlinx-serialization-.*:.*",
                "org.jetbrains:annotations:.*",
                "io.papermc.paper:.*:.*",
            )

        private val DEFAULT_CHECKSTYLE =
            """
            <?xml version="1.0"?>
            <!DOCTYPE module PUBLIC "-//Checkstyle//DTD Checkstyle Configuration 1.3//EN" "https://checkstyle.org/dtds/configuration_1_3.dtd">
            <module name="Checker">
              <module name="TreeWalker">
                <module name="AvoidStarImport"/>
                <module name="UnusedImports"/>
                <module name="EmptyBlock"/>
                <module name="EqualsHashCode"/>
                <module name="NeedBraces"/>
                <module name="MissingOverride"/>
              </module>
            </module>
            """.trimIndent()

        /** Maps module ids to project paths for every project with a `craftkit.yml`. */
        fun moduleProjects(project: Project): Map<String, String> =
            project.rootProject.allprojects
                .filter { it.file("craftkit.yml").isFile }
                .mapNotNull { p -> runCatching { Descriptor.read(p.file("craftkit.yml")).id to p.path }.getOrNull() }
                .toMap()

        private fun moduleNames(
            project: Project,
            descriptor: Descriptor,
        ): Map<String, String> =
            (descriptor.requiredModules + descriptor.optionalModules)
                .mapNotNull { id ->
                    val path = moduleProjects(project)[id] ?: return@mapNotNull null
                    val other = project.rootProject.project(path).file("craftkit.yml")
                    id to Descriptor.read(other).name
                }.toMap()
    }
}
