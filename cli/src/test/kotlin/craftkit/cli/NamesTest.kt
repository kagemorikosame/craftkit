package craftkit.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class NamesTest {
    @Test
    fun `ids are converted to class and package names`() {
        assertEquals("CustomItems", Names.pascal("custom-items"))
        assertEquals("customitems", Names.packageSegment("custom-items"))
        assertEquals("m2fa", Names.packageSegment("2fa"))
    }

    @Test
    fun `invalid ids are rejected`() {
        assertFailsWith<CliError> { Names.validateId("Economy") }
        assertFailsWith<CliError> { Names.validateId("my mod") }
        assertEquals("economy", Names.validateId("economy"))
    }
}
