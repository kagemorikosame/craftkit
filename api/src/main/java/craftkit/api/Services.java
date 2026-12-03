package craftkit.api;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Service registry used for communication between modules / plugins.
 *
 * <p>In development mode it is backed by the DevHost registry; in standalone mode by Bukkit's
 * {@link org.bukkit.plugin.ServicesManager}, so the same code works in both. Contracts should be
 * plain interfaces published by the providing module (Java types in signatures work best across
 * independently built plugin JARs).
 */
public interface Services {

  /**
   * Provides an implementation for a contract. Unregistered automatically when the module stops.
   *
   * @param type contract
   * @param implementation implementation
   * @param <T> contract type
   * @return registration of the provider
   */
  <T> Registration provide(Class<T> type, T implementation);

  /**
   * Looks up the current provider. Do not store the result for long; prefer {@link #ref(Class)}.
   *
   * @param type contract
   * @param <T> contract type
   * @return provider if registered
   */
  <T> Optional<T> find(Class<T> type);

  /**
   * Returns a re-resolving reference to a contract.
   *
   * @param type contract
   * @param <T> contract type
   * @return reference
   */
  <T> ServiceRef<T> ref(Class<T> type);

  /**
   * Observes provider changes (registration, unregistration, hot reload of the provider).
   *
   * @param type contract
   * @param listener receives the new provider or empty; called on the server thread
   * @param <T> contract type
   * @return registration of the listener
   */
  <T> Registration watch(Class<T> type, Consumer<Optional<T>> listener);
}
