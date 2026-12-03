package craftkit.api.command;

import java.util.List;
import org.bukkit.command.CommandSender;

/**
 * A single command execution or tab completion request.
 *
 * @param sender who ran the command
 * @param label alias used
 * @param args arguments (never {@code null})
 */
public record CommandInvocation(CommandSender sender, String label, List<String> args) {

  /** Defensive copy. */
  public CommandInvocation {
    args = List.copyOf(args);
  }

  /**
   * Returns the argument at {@code index} or {@code null}.
   *
   * @param index zero based index
   * @return the argument or {@code null} if absent
   */
  public String arg(int index) {
    return index >= 0 && index < args.size() ? args.get(index) : null;
  }
}
