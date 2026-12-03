package craftkit.cli

/** Naming helpers for generated code. */
object Names {
    private val ID = Regex("[a-z0-9][a-z0-9_-]*")

    fun validateId(id: String): String {
        if (!ID.matches(
                id,
            )
        ) {
            throw CliError("Invalid module id '$id': use lower-case letters, digits, '-' or '_' (e.g. 'economy', 'custom-items')")
        }
        return id
    }

    /** `custom-items` -> `CustomItems` */
    fun pascal(id: String): String =
        id
            .split('-', '_')
            .filter { it.isNotEmpty() }
            .joinToString("") { part -> part.replaceFirstChar { it.uppercaseChar() } }

    /** `custom-items` -> `customitems` (valid Java package segment). */
    fun packageSegment(id: String): String = id.replace("-", "").replace("_", "").let { if (it.first().isDigit()) "m$it" else it }

    fun validatePackage(pkg: String): String {
        val ok = pkg.split('.').all { it.matches(Regex("[a-z_][a-z0-9_]*")) }
        if (!ok) throw CliError("Invalid package '$pkg' (expected something like com.example)")
        return pkg
    }
}
