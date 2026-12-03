package craftkit.extension.database

import org.bukkit.configuration.ConfigurationSection

/**
 * Connection pool settings.
 *
 * @property jdbcUrl JDBC URL, e.g. `jdbc:mysql://localhost:3306/minecraft`
 * @property username database user (optional for file databases)
 * @property password database password
 * @property maximumPoolSize maximum number of pooled connections
 * @property driverClassName JDBC driver class; `null` lets `DriverManager` pick the driver from the URL
 * @property properties extra driver properties (`useSSL`, `cachePrepStmts`, ...)
 */
data class DatabaseSettings(
    val jdbcUrl: String,
    val username: String? = null,
    val password: String? = null,
    val maximumPoolSize: Int = DEFAULT_POOL_SIZE,
    val driverClassName: String? = null,
    val properties: Map<String, String> = emptyMap(),
) {
    init {
        require(jdbcUrl.startsWith("jdbc:")) { "jdbcUrl must start with 'jdbc:' (was '$jdbcUrl')" }
        require(maximumPoolSize > 0) { "maximumPoolSize must be > 0" }
    }

    /** Hides the password. */
    override fun toString(): String =
        "DatabaseSettings(jdbcUrl=$jdbcUrl, username=$username, maximumPoolSize=$maximumPoolSize, driverClassName=$driverClassName)"

    companion object {
        /** Default maximum pool size. */
        const val DEFAULT_POOL_SIZE: Int = 10

        /**
         * Reads settings with an explicit JDBC URL from a config section:
         *
         * ```yaml
         * database:
         *   url: jdbc:mysql://localhost:3306/minecraft
         *   username: root
         *   password: secret
         *   pool-size: 10
         *   driver: com.mysql.cj.jdbc.Driver   # optional
         *   properties:
         *     useSSL: false
         * ```
         *
         * Use [Database.fromConfig] to also support `type: sqlite` / `type: h2` with a file in the module data folder.
         */
        @JvmStatic
        fun fromConfig(section: ConfigurationSection): DatabaseSettings {
            val url =
                requireNotNull(section.getString("url") ?: section.getString("jdbc-url")) {
                    "Missing '${section.currentPath}.url' in database config"
                }
            return DatabaseSettings(
                jdbcUrl = url,
                username = section.getString("username"),
                password = section.getString("password"),
                maximumPoolSize = section.getInt("pool-size", DEFAULT_POOL_SIZE),
                driverClassName = section.getString("driver"),
                properties = section.getConfigurationSection("properties")?.let(::propertiesOf).orEmpty(),
            )
        }

        private fun propertiesOf(section: ConfigurationSection): Map<String, String> =
            section.getKeys(false).associateWith { section.get(it).toString() }
    }
}
