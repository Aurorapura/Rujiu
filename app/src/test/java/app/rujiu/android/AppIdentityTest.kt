package app.rujiu.android

import org.junit.Assert.assertEquals
import org.junit.Test

class AppIdentityTest {
    @Test
    fun `identity is fixed to the approved product name and package`() {
        assertEquals("如旧", AppIdentity.NAME)
        assertEquals("app.rujiu.android", AppIdentity.PACKAGE)
    }
}
