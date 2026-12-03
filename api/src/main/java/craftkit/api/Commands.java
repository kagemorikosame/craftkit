package craftkit.api;

import craftkit.api.command.CommandHandler;
import craftkit.api.command.CommandSpec;

/**
 * Module scoped command registration.
 *
 * <p>Commands are routed through a stable entry point owned by the host, so a hot reload swaps only
 * the handler and players keep their command tree.
 */
public interface Commands {

  /**
   * Registers a command.
   *
   * @param spec command definition
   * @return registration of the command
   * @throws IllegalStateException if another module already owns the name
   */
  Registration register(CommandSpec spec);

  /**
   * Shortcut for a command without options.
   *
   * @param name command name
   * @param handler executor
   * @return registration of the command
   */
  default Registration register(String name, CommandHandler handler) {
    return register(CommandSpec.builder(name, handler).build());
  }
}
