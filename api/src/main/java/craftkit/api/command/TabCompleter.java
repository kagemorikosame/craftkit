package craftkit.api.command;

import java.util.List;

/** Provides tab completion candidates. */
@FunctionalInterface
public interface TabCompleter {

  /**
   * Computes suggestions; the last argument is the one being typed.
   *
   * @param invocation invocation data
   * @return candidates (filtering by prefix is done by the runtime)
   */
  List<String> complete(CommandInvocation invocation);
}
