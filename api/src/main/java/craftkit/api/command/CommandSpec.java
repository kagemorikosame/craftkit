package craftkit.api.command;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Immutable description of a command registered by a module.
 *
 * @param name root command name (lower case, without slash)
 * @param aliases alternative names
 * @param description help text
 * @param usage usage text shown on misuse
 * @param permission permission node or {@code null}
 * @param handler executor
 * @param completer tab completer or {@code null}
 */
public record CommandSpec(
    String name,
    List<String> aliases,
    String description,
    String usage,
    String permission,
    CommandHandler handler,
    TabCompleter completer) {

  /** Validation. */
  public CommandSpec {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(handler, "handler");
    name = name.toLowerCase(Locale.ROOT);
    if (name.isBlank() || name.contains(" ")) {
      throw new IllegalArgumentException("Invalid command name: '" + name + "'");
    }
    aliases = aliases == null ? List.of() : List.copyOf(aliases);
    description = description == null ? "" : description;
    usage = usage == null ? "/" + name : usage;
  }

  /**
   * Starts a builder.
   *
   * @param name command name
   * @param handler executor
   * @return builder
   */
  public static Builder builder(String name, CommandHandler handler) {
    return new Builder(name, handler);
  }

  /** Fluent builder for Java users. */
  public static final class Builder {
    private final String name;
    private final CommandHandler handler;
    private List<String> aliases = List.of();
    private String description = "";
    private String usage;
    private String permission;
    private TabCompleter completer;

    private Builder(String name, CommandHandler handler) {
      this.name = name;
      this.handler = handler;
    }

    /**
     * Sets aliases.
     *
     * @param values aliases
     * @return this
     */
    public Builder aliases(String... values) {
      this.aliases = List.of(values);
      return this;
    }

    /**
     * Sets the description.
     *
     * @param value description
     * @return this
     */
    public Builder description(String value) {
      this.description = value;
      return this;
    }

    /**
     * Sets the usage.
     *
     * @param value usage
     * @return this
     */
    public Builder usage(String value) {
      this.usage = value;
      return this;
    }

    /**
     * Sets the permission.
     *
     * @param value permission node
     * @return this
     */
    public Builder permission(String value) {
      this.permission = value;
      return this;
    }

    /**
     * Sets the tab completer.
     *
     * @param value completer
     * @return this
     */
    public Builder completer(TabCompleter value) {
      this.completer = value;
      return this;
    }

    /**
     * Builds the spec.
     *
     * @return spec
     */
    public CommandSpec build() {
      return new CommandSpec(name, aliases, description, usage, permission, handler, completer);
    }
  }
}
