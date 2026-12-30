package org.hamconfig.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MaidenheadLocatorTest {
    @Test
    fun `converts reference W1AW coordinates at each precision`() {
        val lat = 41.714775
        val lon = -72.727260
        assertEquals("FN31", MaidenheadLocator.fromLatLon(lat, lon, 4))
        assertEquals("FN31pr", MaidenheadLocator.fromLatLon(lat, lon, 6))
        assertEquals("FN31pr21", MaidenheadLocator.fromLatLon(lat, lon, 8))
        assertEquals("FN31pr21rn", MaidenheadLocator.fromLatLon(lat, lon, 10))
    }

    @Test
    fun `converts zero and other global coordinates`() {
        assertEquals("JJ00aa", MaidenheadLocator.fromLatLon(0.0, 0.0))
        assertEquals("QF56od", MaidenheadLocator.fromLatLon(-33.8688, 151.2093))
        assertEquals("IO91wm", MaidenheadLocator.fromLatLon(51.5074, -0.1278))
        assertEquals("RA90wc", MaidenheadLocator.fromLatLon(-89.9, 179.9))
    }

    @Test
    fun `rejects invalid coordinates and precision`() {
        assertThrows(IllegalArgumentException::class.java) {
            MaidenheadLocator.fromLatLon(90.0, 0.0)
        }
        assertEquals("AA00aa", MaidenheadLocator.fromLatLon(-90.0, -180.0))
        assertThrows(IllegalArgumentException::class.java) {
            MaidenheadLocator.fromLatLon(0.0, 180.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            MaidenheadLocator.fromLatLon(0.0, 0.0, 5)
        }
    }
}
