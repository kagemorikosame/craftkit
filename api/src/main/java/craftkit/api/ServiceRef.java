package craftkit.api;

import java.util.Optional;

/**
 * Lazily re-resolved service reference.
 *
 * <p>Keep a {@code ServiceRef} instead of the service object itself: after the providing module is
 * hot reloaded the reference transparently resolves the new implementation, and the old class
 * loader can be garbage collected.
 *
 * @param <T> service contract type
 */
public interface ServiceRef<T> {

  /**
   * Returns the service contract type.
   *
   * @return contract class
   */
  Class<T> type();

  /**
   * Resolves the current provider.
   *
   * @return provider if one is registered
   */
  Optional<T> find();

  /**
   * Resolves the current provider or fails.
   *
   * @return provider
   * @throws IllegalStateException when no provider is registered
   */
  default T get() {
    return find()
        .orElseThrow(() -> new IllegalStateException("Service not available: " + type().getName()));
  }

  /**
   * Returns whether a provider is currently registered.
   *
   * @return {@code true} if available
   */
  default boolean isAvailable() {
    return find().isPresent();
  }
}
