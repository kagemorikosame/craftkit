package craftkit.api;

/**
 * Tracks resources owned by a module and releases them in reverse registration order.
 *
 * <p>Use it for anything the SDK does not manage for you (threads, sockets, listeners registered
 * directly with the Paper API, ...). Resources registered after the scope was closed are closed
 * immediately.
 */
public interface ResourceScope extends AutoCloseable {

  /**
   * Registers a resource to be closed with this scope.
   *
   * @param resource resource to track
   * @param <T> resource type
   * @return the same resource, for chaining
   */
  <T extends AutoCloseable> T register(T resource);

  /**
   * Registers an action to run when the scope closes.
   *
   * @param action cleanup action
   * @return registration that removes (without running) the action when closed early
   */
  Registration onClose(Runnable action);

  /**
   * Creates a nested scope that is closed together with this one (or earlier, manually).
   *
   * @param name diagnostic name
   * @return the child scope
   */
  ResourceScope child(String name);

  /**
   * Returns whether this scope was already closed.
   *
   * @return {@code true} once {@link #close()} was called
   */
  boolean isClosed();

  /** Closes all tracked resources in reverse order. Failures are logged, not thrown. */
  @Override
  void close();
}
