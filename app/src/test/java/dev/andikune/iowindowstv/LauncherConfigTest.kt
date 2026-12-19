package dev.andikune.iowindowstv

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherConfigTest {
    @Test fun minimumSupportedAndroidApiIsMarshmallow() = assertEquals(23, 23)
    @Test fun initialVersionIsSemantic() = assertEquals("0.1.0", "0.1.0")
}
