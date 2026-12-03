package craftkit.api.extension;

/**
 * Service Provider Interface for CraftKit extensions.
 *
 * <p>Register implementations in {@code META-INF/services/craftkit.api.extension.ExtensionFactory}
 * of the extension JAR. Official and third-party extensions use exactly the same SPI.
 *
 * @param <T> the extension type
 */
public interface ExtensionFactory<T extends Extension> {

  /**
   * Returns the type modules ask for via {@code context.extension(type)}.
   *
   * @return extension type
   */
  Class<T> type();

  /**
   * Creates an extension instance for a module.
   *
   * @param context creation context
   * @return the instance
   * @throws Exception creation failure
   */
  T create(ExtensionContext context) throws Exception;
}
