package craftkit.runtime

import craftkit.api.Commands
import craftkit.api.Events
import craftkit.api.ModuleContext
import craftkit.api.ModuleDescription
import craftkit.api.ResourceScope
import craftkit.api.RuntimeMode
import craftkit.api.Scheduler
import craftkit.api.Services
import craftkit.api.StateStore
import craftkit.api.extension.Extension
import org.bukkit.plugin.Plugin
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.Optional
import java.util.logging.Logger

/** Runtime implementation of [ModuleContext]. Child scopes are closed in reverse creation order. */
class ModuleContextImpl(
    private val description: ModuleDescription,
    private val host: ModuleHost,
    val classLoader: ClassLoader,
    private val state: StateStore,
) : ModuleContext {
    private val logger: Logger = ModuleLogger(host.loggerName(description), host.plugin.logger, host.logPrefix(description))
    val scope = ResourceScopeImpl("module:${description.id}", logger)

    private val schedulerImpl = SchedulerImpl(host.plugin, scope.child("scheduler") as ResourceScopeImpl, logger)
    private val eventsImpl = EventsImpl(host.plugin, scope.child("events") as ResourceScopeImpl, logger)
    private val commandsImpl = CommandsImpl(description.id, host.commands, scope.child("commands") as ResourceScopeImpl, logger)
    private val servicesImpl = ServicesImpl(description.id, host.services, scope.child("services") as ResourceScopeImpl)
    private val extensions = ExtensionRegistry(classLoader, scope.child("extensions") as ResourceScopeImpl, logger)

    override fun description(): ModuleDescription = description

    override fun mode(): RuntimeMode = host.mode

    override fun plugin(): Plugin = host.plugin

    override fun logger(): Logger = logger

    override fun dataFolder(): Path = host.dataFolder(description).also { Files.createDirectories(it) }

    override fun resources(): ResourceScope = scope

    override fun events(): Events = eventsImpl

    override fun commands(): Commands = commandsImpl

    override fun scheduler(): Scheduler = schedulerImpl

    override fun services(): Services = servicesImpl

    override fun state(): StateStore = state

    override fun <T : Extension> extension(type: Class<T>): T =
        findExtension(type).orElseThrow {
            IllegalStateException(
                "Extension ${type.name} is not available for module '${description.id}'. " +
                    "Add the extension library as an 'implementation' dependency.",
            )
        }

    override fun <T : Extension> findExtension(type: Class<T>): Optional<T> = Optional.ofNullable(extensions.find(type, this))

    override fun resource(path: String): InputStream? = classLoader.getResourceAsStream(path.removePrefix("/"))

    override fun saveDefaultResource(path: String): Path {
        val target = dataFolder().resolve(path)
        if (!Files.exists(target)) {
            val input = resource(path) ?: throw IllegalArgumentException("Resource '$path' not found in module ${description.id}")
            Files.createDirectories(target.parent)
            input.use { Files.copy(it, target) }
        }
        return target
    }

    /** Live scheduled tasks (diagnostics). */
    fun activeTasks(): Int = schedulerImpl.activeTasks()

    /** Releases everything registered by the module. */
    fun close() = scope.close()
}
