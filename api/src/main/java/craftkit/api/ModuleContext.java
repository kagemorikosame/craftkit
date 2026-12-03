package craftkit.api;

import craftkit.api.extension.Extension;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.Server;
import org.bukkit.plugin.Plugin;

/**
 * Everything a module may use. Instances are only valid while the module is enabled; do not keep
 * them in static fields or other modules.
 */
public interface ModuleContext {

  /**
   * Returns the parsed descriptor.
   *
   * @return descriptor
   */
  ModuleDescription description();

  /**
   * Returns the module id.
   *
   * @return id
   */
  default String id() {
    return description().id();
  }

  /**
   * Returns the execution mode.
   *
   * @return mode
   */
  RuntimeMode mode();

  /**
   * Returns the Paper plugin that hosts the module (DevHost or the standalone plugin itself). Pass
   * it to Paper APIs that require a plugin owner; prefer the CraftKit registries so resources are
   * released on reload.
   *
   * @return host plugin
   */
  Plugin plugin();

  /**
   * Returns the server.
   *
   * @return server
   */
  default Server server() {
    return plugin().getServer();
  }

  /**
   * Returns a logger that prefixes messages with the module id.
   *
   * @return logger
   */
  Logger logger();

  /**
   * Returns the module data folder (created on demand).
   *
   * @return data folder
   */
  Path dataFolder();

  /**
   * Returns the module root resource scope.
   *
   * @return scope
   */
  ResourceScope resources();

  /**
   * Returns event registration.
   *
   * @return events
   */
  Events events();

  /**
   * Returns command registration.
   *
   * @return commands
   */
  Commands commands();

  /**
   * Returns the scheduler.
   *
   * @return scheduler
   */
  Scheduler scheduler();

  /**
   * Returns the service registry.
   *
   * @return services
   */
  Services services();

  /**
   * Returns the reload-surviving state store.
   *
   * @return state
   */
  StateStore state();

  /**
   * Returns (creating on first use) an extension bundled with the module.
   *
   * @param type extension type
   * @param <T> extension type
   * @return extension instance bound to this module
   * @throws IllegalStateException if the extension is not on the module classpath
   */
  <T extends Extension> T extension(Class<T> type);

  /**
   * Returns an extension if it is available.
   *
   * @param type extension type
   * @param <T> extension type
   * @return extension if available
   */
  <T extends Extension> Optional<T> findExtension(Class<T> type);

  /**
   * Opens a resource packaged in the module JAR.
   *
   * @param path path inside the JAR, e.g. {@code config.yml}
   * @return stream or {@code null} when absent; the caller closes it
   */
  InputStream resource(String path);

  /**
   * Copies a packaged resource into the data folder unless it already exists.
   *
   * @param path path inside the JAR
   * @return target file
   */
  Path saveDefaultResource(String path);
}
