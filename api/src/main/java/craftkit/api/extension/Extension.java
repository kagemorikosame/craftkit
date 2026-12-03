package craftkit.api.extension;

/**
 * A reusable library feature bound to one module (GUI, database, config, ...).
 *
 * <p>Extensions are created per module through an {@link ExtensionFactory} discovered with {@link
 * java.util.ServiceLoader} and are closed when the module stops.
 */
public interface Extension extends AutoCloseable {

  /** Releases resources owned by the extension. Default: nothing. */
  @Override
  default void close() {}
}
