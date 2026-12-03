package craftkit.api;

import java.util.List;
import java.util.Objects;

/**
 * Parsed {@code craftkit.yml}.
 *
 * @param id unique lower-case id ({@code economy})
 * @param name display / plugin name ({@code Economy})
 * @param version module version
 * @param main fully qualified class implementing {@link Module}
 * @param apiVersion Paper api-version
 * @param description description
 * @param authors authors
 * @param website website
 * @param requiredPlugins Paper plugins that must be enabled
 * @param optionalPlugins Paper plugins used when present
 * @param requiredModules CraftKit modules that must be enabled first
 * @param optionalModules CraftKit modules used when present
 * @param hotReload whether DevHost reloads the module on change
 * @param preserveState whether {@link StateStore} survives reloads
 */
public record ModuleDescription(
    String id,
    String name,
    String version,
    String main,
    String apiVersion,
    String description,
    List<String> authors,
    String website,
    List<String> requiredPlugins,
    List<String> optionalPlugins,
    List<String> requiredModules,
    List<String> optionalModules,
    boolean hotReload,
    boolean preserveState) {

  /** Validation. */
  public ModuleDescription {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(main, "main");
    if (!id.matches("[a-z0-9][a-z0-9_-]*")) {
      throw new IllegalArgumentException(
          "Invalid module id '" + id + "': use lower-case letters, digits, '-' or '_'");
    }
    name = name == null || name.isBlank() ? id : name;
    version = version == null ? "0.0.0" : version;
    apiVersion = apiVersion == null ? "1.21" : apiVersion;
    description = description == null ? "" : description;
    authors = authors == null ? List.of() : List.copyOf(authors);
    website = website == null ? "" : website;
    requiredPlugins = requiredPlugins == null ? List.of() : List.copyOf(requiredPlugins);
    optionalPlugins = optionalPlugins == null ? List.of() : List.copyOf(optionalPlugins);
    requiredModules = requiredModules == null ? List.of() : List.copyOf(requiredModules);
    optionalModules = optionalModules == null ? List.of() : List.copyOf(optionalModules);
  }

  /**
   * Returns all module dependencies (required first).
   *
   * @return dependency ids
   */
  public List<String> allModuleDependencies() {
    var all = new java.util.ArrayList<String>(requiredModules);
    all.addAll(optionalModules);
    return List.copyOf(all);
  }
}
