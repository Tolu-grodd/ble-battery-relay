package dev.batteryrelay.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerLogicTest {
    @Test fun `parses the latest reading`() {
        val latest = Api.parseLatest("""{"t":100,"soc":78,"volts":null,"ageSeconds":12,"stale":false}""")
        assertEquals(Latest(78, 12, false), latest)
    }

    @Test fun `parses history`() {
        val history = Api.parseHistory("""{"hours":24,"readings":[{"t":1,"soc":50},{"t":2,"soc":51}]}""")
        assertEquals(listOf(Point(1, 50), Point(2, 51)), history)
    }

    @Test fun `offline hub wins over low battery`() {
        assertEquals(AlertPolicy.HUB_OFFLINE, AlertPolicy.condition(Latest(5, 900, true), 20))
    }

    @Test fun `low battery and normal states`() {
        assertEquals(AlertPolicy.LOW_BATTERY, AlertPolicy.condition(Latest(20, 10, false), 20))
        assertEquals(AlertPolicy.NONE, AlertPolicy.condition(Latest(21, 10, false), 20))
    }

    @Test fun `does not repeat the same alert`() {
        assertTrue(AlertPolicy.shouldNotify(AlertPolicy.LOW_BATTERY, AlertPolicy.NONE))
        assertFalse(AlertPolicy.shouldNotify(AlertPolicy.LOW_BATTERY, AlertPolicy.LOW_BATTERY))
        assertFalse(AlertPolicy.shouldNotify(AlertPolicy.NONE, AlertPolicy.LOW_BATTERY))
    }
}
