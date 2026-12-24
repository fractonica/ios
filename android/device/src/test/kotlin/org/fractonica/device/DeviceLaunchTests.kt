package org.fractonica.device

import org.fractonica.instruments.PairingDraft
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceLaunchTests {
    @Test
    fun howItWasStarted() {
        assertEquals("a person says nothing", DeviceLaunch(), DeviceLaunch.parse(null as String?))
        assertEquals(DeviceLaunch(), DeviceLaunch.parse("  "))
        assertEquals(DeviceLaunch(demo = "paired"), DeviceLaunch.parse("--demo paired"))
        assertEquals(
            DeviceLaunch(home = "one", form = PairingDraft("http://10.0.2.2:7624", "W9SR-JDWZ")),
            DeviceLaunch.parse("--home one  --form http://10.0.2.2:7624 W9SR-JDWZ"),
        )
        assertEquals(DeviceLaunch(demo = "live", page = "http://10.0.2.2:80/"), DeviceLaunch.parse("--page http://10.0.2.2:80/ --demo live"))
        // Half a form is none.
        assertEquals(DeviceLaunch(), DeviceLaunch.parse("--form http://10.0.2.2:7624"))
    }
}
