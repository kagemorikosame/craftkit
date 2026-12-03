package craftkit.api.command;

import java.io.Serial;

/** Thrown by command handlers to abort with a user facing (red) message. */
public class CommandFailure extends RuntimeException {
  @Serial private static final long serialVersionUID = 1L;

  /**
   * Creates the failure.
   *
   * @param message message shown to the sender
   */
  public CommandFailure(String message) {
    super(message, null, false, false);
  }
}
