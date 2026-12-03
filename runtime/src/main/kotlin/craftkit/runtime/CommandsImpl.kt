package craftkit.runtime

import craftkit.api.Commands
import craftkit.api.Registration
import craftkit.api.command.CommandSpec
import java.util.logging.Logger

internal class CommandsImpl(
    private val owner: String,
    private val bridge: CommandBridge,
    private val scope: ResourceScopeImpl,
    private val logger: Logger,
) : Commands {
    override fun register(spec: CommandSpec): Registration {
        val registration = bridge.bind(owner, spec, logger)
        return scope.track { registration.close() }
    }
}
