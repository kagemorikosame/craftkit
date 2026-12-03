package craftkit.api;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Key/value state that survives hot reloads (development) when {@code preserve-state} is enabled.
 *
 * <p>Only JSON compatible values are accepted: {@code null}, {@link String}, {@link Number}, {@link
 * Boolean}, {@link UUID} (stored as string), {@link List} and {@link Map} with string keys of those
 * types. This restriction guarantees that no class of the old module generation is retained.
 */
public interface StateStore {

  /**
   * Stores a value.
   *
   * @param key key
   * @param value JSON compatible value, {@code null} removes the key
   * @throws IllegalArgumentException if the value type is not supported
   */
  void put(String key, Object value);

  /**
   * Returns the raw value.
   *
   * @param key key
   * @return value (numbers may come back as a different {@link Number} subtype)
   */
  Optional<Object> get(String key);

  /**
   * Returns a string value.
   *
   * @param key key
   * @param def default
   * @return value or default
   */
  String getString(String key, String def);

  /**
   * Returns an int value.
   *
   * @param key key
   * @param def default
   * @return value or default
   */
  int getInt(String key, int def);

  /**
   * Returns a long value.
   *
   * @param key key
   * @param def default
   * @return value or default
   */
  long getLong(String key, long def);

  /**
   * Returns a double value.
   *
   * @param key key
   * @param def default
   * @return value or default
   */
  double getDouble(String key, double def);

  /**
   * Returns a boolean value.
   *
   * @param key key
   * @param def default
   * @return value or default
   */
  boolean getBoolean(String key, boolean def);

  /**
   * Returns a UUID value.
   *
   * @param key key
   * @return value if present and parseable
   */
  Optional<UUID> getUuid(String key);

  /**
   * Returns a map value (e.g. {@code UUID -> balance}).
   *
   * @param key key
   * @return copy of the map, empty if absent
   */
  Map<String, Object> getMap(String key);

  /**
   * Returns a list value.
   *
   * @param key key
   * @return copy of the list, empty if absent
   */
  List<Object> getList(String key);

  /**
   * Removes a key.
   *
   * @param key key
   */
  void remove(String key);

  /**
   * Returns all keys.
   *
   * @return keys snapshot
   */
  Set<String> keys();

  /** Removes everything. */
  void clear();

  /**
   * Returns whether this store was restored from a previous generation of the module.
   *
   * @return {@code true} after a hot reload with preserved state
   */
  boolean isRestored();
}
