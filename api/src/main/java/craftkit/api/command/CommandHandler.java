package craftkit.api.command;

/** Executes a command. Throw {@link CommandFailure} to show an error message to the sender. */
@FunctionalInterface
public interface CommandHandler {

  /**
   * Executes the command.
   *
   * @param invocation invocation data
   * @throws Exception any failure; unexpected exceptions are logged and reported generically
   */
  void execute(CommandInvocation invocation) throws Exception;
}
