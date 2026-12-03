package craftkit.runtime

import java.util.logging.LogRecord
import java.util.logging.Logger

/** Logger that forwards to the host plugin logger, optionally prefixing messages with the module id. */
class ModuleLogger(
    name: String,
    parentLogger: Logger,
    private val prefix: String?,
) : Logger(name, null) {
    init {
        parent = parentLogger
        useParentHandlers = true
    }

    override fun log(record: LogRecord) {
        if (prefix != null && record.message != null && !record.message.startsWith(prefix)) {
            record.message = "$prefix ${record.message}"
        }
        super.log(record)
    }
}
