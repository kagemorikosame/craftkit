package craftkit.devhost

import craftkit.api.ModuleDescription
import craftkit.runtime.DescriptorParser
import craftkit.runtime.ModuleInstance
import craftkit.runtime.StateStoreImpl
import org.bukkit.plugin.Plugin
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.HexFormat
import java.util.logging.Level
import java.util.logging.Logger
import java.util.zip.ZipFile
import kotlin.io.path.exists
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Loads, reloads and unloads module generations.
 *
 * A reload of module `X` follows these steps (all on the server thread):
 * 1. Copy the new JAR to a generation-specific file and create new class loaders for `X` and every
 *    module depending on it (dependents must link against the new contract classes).
 * 2. Pre-validate the main classes. On failure the running generation is kept untouched.
 * 3. Disable the old generations (dependents first) and snapshot their state as JSON.
 * 4. Enable the new generations (dependencies first) with the restored state.
 * 5. If enabling fails, roll back: stop what was started and restart the previous generations.
 * 6. Commit: close the old class loaders and hand them to the [LeakTracker].
 */
class ModuleManager(
    private val plugin: Plugin,
    private val dirs: DevHostDirs,
    private val persistState: Boolean,
) {
    private val logger: Logger = plugin.logger
    val host = DevModuleHost(plugin, dirs.data) { id -> loaded[id]?.instance?.isEnabled == true }
    val leaks = LeakTracker()

    /** A discovered module JAR in the modules directory. */
    data class Source(
        val description: ModuleDescription,
        val path: Path,
        val checksum: String,
    )

    /** A running module generation. */
    class Loaded(
        val source: Source,
        val generation: Int,
        val jar: Path,
        val loader: ModuleClassLoader,
        val instance: ModuleInstance,
        val loadedAt: Long = System.currentTimeMillis(),
    ) {
        val id: String get() = source.description.id
    }

    private val loaded = LinkedHashMap<String, Loaded>()
    private val failures = LinkedHashMap<String, String>()
    private val disabledByUser = HashSet<String>()
    private var generationCounter = 0

    fun loadedModules(): List<Loaded> = loaded.values.toList()

    fun failures(): Map<String, String> = failures.toMap()

    fun isDisabledByUser(id: String) = id in disabledByUser

    // ------------------------------------------------------------------ discovery

    fun scan(): Map<String, Source> {
        val result = LinkedHashMap<String, Source>()
        if (!dirs.modules.exists()) return result
        val jars =
            dirs.modules
                .listDirectoryEntries("*.jar")
                .filter { it.isRegularFile() }
                .sortedBy { it.name }
        for (jar in jars) {
            try {
                val source = readSource(jar)
                val previous = result.putIfAbsent(source.description.id, source)
                if (previous != null) {
                    logger.severe(
                        "Duplicate module id '${source.description.id}' in ${jar.name} and ${previous.path.name}; ignoring ${jar.name}",
                    )
                }
            } catch (e: Exception) {
                logger.severe("Cannot read module ${jar.name}: ${e.message}")
                failures[jar.name.removeSuffix(".jar")] = "Invalid module JAR: ${e.message}"
            }
        }
        return result
    }

    private fun readSource(jar: Path): Source {
        val bytes = Files.readAllBytes(jar)
        val checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
        val text =
            ZipFile(jar.toFile()).use { zip ->
                val entry = zip.getEntry(DescriptorParser.FILE_NAME) ?: error("${DescriptorParser.FILE_NAME} missing")
                zip.getInputStream(entry).use { it.reader().readText() }
            }
        return Source(DescriptorParser.parse(text), jar, checksum)
    }

    // ---------------------------------------------------------------- operations

    /** Initial load of everything in the modules directory. */
    fun loadAll() {
        val sources = scan()
        apply(sources, sources.keys)
    }

    /**
     * Synchronises running modules with the modules directory: changed JARs are reloaded, new ones
     * loaded, removed ones unloaded. [forced] ids are reloaded even if unchanged.
     */
    fun sync(forced: Set<String> = emptySet()) {
        val sources = scan()
        val removed = loaded.keys.filter { it !in sources }
        removed.forEach { id ->
            logger.info("Module JAR of '$id' removed; unloading")
            unload(id, keepDisabledFlag = false)
        }
        val changed =
            sources.values
                .filter { source ->
                    val current = loaded[source.description.id]
                    when {
                        source.description.id in disabledByUser -> {
                            false
                        }

                        current == null -> {
                            true
                        }

                        current.source.checksum != source.checksum -> {
                            if (source.description.hotReload || source.description.id in forced) {
                                true
                            } else {
                                val id = source.description.id
                                logger.info("Module '$id' changed but hot-reload is disabled; run /craftkit reload $id")
                                false
                            }
                        }

                        else -> {
                            source.description.id in forced
                        }
                    }
                }.map { it.description.id }
                .toSet()
        val forcedExisting = forced.filter { it in sources }.toSet()
        if (changed.isNotEmpty() || forcedExisting.isNotEmpty()) apply(sources, changed + forcedExisting)
    }

    /** Reloads modules by id (and their dependents). */
    fun reload(ids: Collection<String>) {
        disabledByUser.removeAll(ids.toSet())
        sync(ids.toSet())
    }

    /** Enables a module previously disabled with [disable]. */
    fun enable(id: String) {
        disabledByUser.remove(id)
        sync(setOf(id))
    }

    /** Disables a module (and its dependents) until [enable] / reload. */
    fun disable(id: String) {
        disabledByUser += id
        unload(id, keepDisabledFlag = true)
    }

    /** Stops every module (server shutdown). */
    fun disableAll() {
        val order = topologicalOrder(loaded.mapValues { it.value.source.description }, loaded.keys)
        for (id in order.asReversed()) {
            val module = loaded.remove(id) ?: continue
            stop(module, persist = persistState)
            retire(module)
        }
        host.commands.shutdown()
    }

    // ------------------------------------------------------------------ internals

    private fun unload(
        id: String,
        keepDisabledFlag: Boolean,
    ) {
        val affected = dependentsClosure(setOf(id))
        val order = topologicalOrder(loaded.mapValues { it.value.source.description }, affected)
        for (target in order.asReversed()) {
            val module = loaded.remove(target) ?: continue
            stop(module, persist = false)
            retire(module)
            logger.info("Disabled module '$target'")
            if (target != id && !keepDisabledFlag) failures[target] = "Dependency '$id' was unloaded"
        }
    }

    /** Loads / reloads [requested] modules together with every loaded module that depends on them. */
    private fun apply(
        sources: Map<String, Source>,
        requested: Set<String>,
    ) {
        val started = System.nanoTime()
        val targets = dependentsClosure(requested).filter { it in sources }.toSet()
        if (targets.isEmpty()) return
        val descriptions = sources.mapValues { it.value.description }
        val order =
            try {
                topologicalOrder(descriptions, targets)
            } catch (e: IllegalStateException) {
                logger.severe(e.message)
                targets.forEach { failures[it] = e.message ?: "dependency cycle" }
                return
            }

        val viable = prepareAll(order, sources)
        if (viable.isEmpty()) return
        // Modules whose new generation failed preparation keep running, so their dependents must too.
        val toReplace = viable.keys.filter { id -> descriptions.getValue(id).requiredModules.none { it in targets && it !in viable } }
        val oldGenerations = stopAll(topologicalOrder(descriptions, toReplace.filter { it in loaded }.toSet()).asReversed())
        val snapshots =
            oldGenerations.mapValuesTo(HashMap()) {
                it.value.instance.state
                    .toJson()
            }

        val startedNow = ArrayList<Loaded>()
        for (id in toReplace) {
            val p = viable.getValue(id)
            val instance = ModuleInstance(p.source.description, p.loader, host, restoreState(p.source.description, snapshots[id]))
            try {
                instance.enable()
            } catch (e: Exception) {
                rollback(id, e, startedNow, viable.values, oldGenerations, snapshots)
                return
            }
            val module = Loaded(p.source, p.generation, p.jar, p.loader, instance)
            loaded[id] = module
            startedNow += module
            failures.remove(id)
        }

        // Commit.
        oldGenerations.values.forEach(::retire)
        viable.filterKeys { it !in toReplace }.values.forEach(::discard)
        val millis = (System.nanoTime() - started) / 1_000_000
        for (module in startedNow) {
            val verb = if (module.id in oldGenerations) "Reloaded" else "Loaded"
            logger.info(
                "$verb module '${module.id}' v${module.source.description.version} (generation #${module.generation}) in ${millis}ms",
            )
        }
    }

    /** Steps 1 + 2: new class loaders and pre-validation, without touching running generations. */
    private fun prepareAll(
        order: List<String>,
        sources: Map<String, Source>,
    ): Map<String, Prepared> {
        val prepared = LinkedHashMap<String, Prepared>()
        for (id in order) {
            val source = sources.getValue(id)
            val problem = checkDependencies(source.description, prepared.keys)
            if (problem != null) {
                failures[id] = problem
                logger.severe("Cannot load module '$id': $problem")
                continue
            }
            try {
                prepared[id] = prepare(source, prepared)
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                failures[id] = message
                logger.severe("Module '$id' rejected before reload (keeping the running version): $message")
            }
        }
        // Drop modules whose required dependency is neither prepared nor running.
        val viable = LinkedHashMap<String, Prepared>()
        for ((id, p) in prepared) {
            val brokenDep =
                p.source.description.requiredModules
                    .firstOrNull { it !in viable && loaded[it] == null }
            if (brokenDep == null) {
                viable[id] = p
            } else {
                discard(p)
                failures[id] = "Required module '$brokenDep' failed to load"
            }
        }
        return viable
    }

    /** Step 3: stops old generations (dependents first). */
    private fun stopAll(stopOrder: List<String>): LinkedHashMap<String, Loaded> {
        val oldGenerations = LinkedHashMap<String, Loaded>()
        for (id in stopOrder) {
            val old = loaded.remove(id) ?: continue
            stop(old, persist = false)
            oldGenerations[id] = old
        }
        return oldGenerations
    }

    /** Step 5: a new generation failed to start - stop what was started and restart the old generations. */
    private fun rollback(
        failedId: String,
        error: Exception,
        startedNow: List<Loaded>,
        prepared: Collection<Prepared>,
        oldGenerations: Map<String, Loaded>,
        snapshots: MutableMap<String, String>,
    ) {
        logger.log(Level.SEVERE, "Module '$failedId' failed to start; rolling back to the previous generation", error.cause ?: error)
        failures[failedId] = error.message ?: "enable failed"
        for (module in startedNow.asReversed()) {
            loaded.remove(module.id)
            stop(module, persist = false)
            snapshots[module.id] = module.instance.state.toJson()
        }
        prepared.forEach(::discard)
        // Restart in dependency order (the stop order was dependents first).
        for (old in oldGenerations.values.reversed()) {
            val instance = ModuleInstance(old.source.description, old.loader, host, restoreState(old.source.description, snapshots[old.id]))
            try {
                instance.enable()
                loaded[old.id] = Loaded(old.source, old.generation, old.jar, old.loader, instance)
                logger.warning("Module '${old.id}' restored to generation #${old.generation}")
            } catch (e: Exception) {
                failures[old.id] = "Rollback failed: ${e.message}"
                logger.log(Level.SEVERE, "Rollback of '${old.id}' failed; module stays disabled", e)
                retire(old)
            }
        }
    }

    private class Prepared(
        val source: Source,
        val generation: Int,
        val jar: Path,
        val loader: ModuleClassLoader,
    )

    private fun prepare(
        source: Source,
        prepared: Map<String, Prepared>,
    ): Prepared {
        val generation = ++generationCounter
        val jar = dirs.generations.resolve("${source.description.id}-$generation.jar")
        Files.createDirectories(jar.parent)
        Files.copy(source.path, jar, StandardCopyOption.REPLACE_EXISTING)
        val dependencyLoaders =
            source.description.allModuleDependencies().mapNotNull { dep -> prepared[dep]?.loader ?: loaded[dep]?.loader }
        val loader = ModuleClassLoader(source.description.id, generation, jar, plugin.javaClass.classLoader, dependencyLoaders)
        try {
            ModuleInstance.loadMainClass(source.description, loader)
        } catch (e: Exception) {
            loader.close()
            Files.deleteIfExists(jar)
            throw e
        }
        return Prepared(source, generation, jar, loader)
    }

    private fun discard(prepared: Prepared) {
        runCatching { prepared.loader.close() }
        runCatching { Files.deleteIfExists(prepared.jar) }
    }

    private fun checkDependencies(
        description: ModuleDescription,
        preparedIds: Set<String>,
    ): String? {
        val pm = plugin.server.pluginManager
        description.requiredPlugins.firstOrNull { pm.getPlugin(it)?.isEnabled != true }?.let {
            return "Required plugin '$it' is not installed or not enabled"
        }
        description.requiredModules.firstOrNull { dep -> dep !in preparedIds && loaded[dep] == null }?.let {
            return "Required module '$it' is not available"
        }
        return null
    }

    private fun stop(
        module: Loaded,
        persist: Boolean,
    ) {
        val started = System.nanoTime()
        module.instance.disable()
        if (persist && module.source.description.preserveState) {
            runCatching {
                val file = stateFile(module.id)
                Files.createDirectories(file.parent)
                file.writeText(module.instance.state.toJson())
            }.onFailure { logger.log(Level.WARNING, "Could not persist state of '${module.id}'", it) }
        }
        val millis = (System.nanoTime() - started) / 1_000_000
        if (millis > 1000) logger.warning("Stopping '${module.id}' took ${millis}ms")
    }

    private fun retire(module: Loaded) {
        runCatching { module.loader.close() }
        leaks.retire(module.loader)
        if (!runCatching { Files.deleteIfExists(module.jar) }.getOrDefault(false)) {
            // Windows may still hold the file; it is cleaned on next start.
        }
    }

    private fun restoreState(
        description: ModuleDescription,
        snapshot: String?,
    ): StateStoreImpl {
        if (!description.preserveState) return StateStoreImpl()
        if (snapshot != null) return StateStoreImpl.fromJson(snapshot)
        val file = stateFile(description.id)
        if (persistState && file.exists()) {
            return runCatching { StateStoreImpl.fromJson(file.readText()) }.getOrElse { StateStoreImpl() }
        }
        return StateStoreImpl()
    }

    private fun stateFile(id: String): Path = dirs.data.resolve(id).resolve(".craftkit-state.json")

    /** [ids] plus every loaded module that (transitively) depends on them. */
    private fun dependentsClosure(ids: Set<String>): Set<String> {
        val result = LinkedHashSet(ids)
        var changed = true
        while (changed) {
            changed = false
            for (module in loaded.values) {
                if (module.id !in result &&
                    module.source.description
                        .allModuleDependencies()
                        .any { it in result }
                ) {
                    result += module.id
                    changed = true
                }
            }
        }
        return result
    }

    companion object {
        /** Orders [subset] so dependencies come first. Throws on cycles. */
        fun topologicalOrder(
            descriptions: Map<String, ModuleDescription>,
            subset: Set<String>,
        ): List<String> {
            val result = ArrayList<String>()
            val state = HashMap<String, Int>() // 1 = visiting, 2 = done

            fun visit(
                id: String,
                path: List<String>,
            ) {
                when (state[id]) {
                    2 -> return
                    1 -> error("Dependency cycle detected: ${(path + id).joinToString(" -> ")}")
                }
                state[id] = 1
                descriptions[id]?.allModuleDependencies()?.filter { it in subset }?.forEach { visit(it, path + id) }
                state[id] = 2
                result += id
            }
            subset.sorted().forEach { visit(it, emptyList()) }
            return result
        }
    }
}
