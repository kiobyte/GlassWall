package io.github.kiobyte.glasswall

import io.github.kiobyte.glasswall.config.ConsistencyLevel
import io.github.kiobyte.glasswall.config.LocationPresets
import io.github.kiobyte.glasswall.config.SpoofSanitizers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone
import kotlin.math.abs

class ConsistencyValidatorTest {

    @Test
    fun jitterStaysWithinRealisticBounds() {
        val baseLat = 37.7749
        val baseLon = -122.4194

        val (noJitterLat, noJitterLon) = SpoofSanitizers.applyCoordinateJitter(
            latitude = baseLat,
            longitude = baseLon,
            jitterEnabled = false,
            unitRandomLat = 1.0,
            unitRandomLon = -1.0
        )
        assertEquals(baseLat, noJitterLat, 0.0)
        assertEquals(baseLon, noJitterLon, 0.0)

        val (jLat, jLon) = SpoofSanitizers.applyCoordinateJitter(
            latitude = baseLat,
            longitude = baseLon,
            jitterEnabled = true,
            unitRandomLat = 1.0,
            unitRandomLon = -1.0
        )
        assertTrue(abs(jLat - baseLat) in 0.000029..0.000031)
        assertTrue(abs(jLon - baseLon) in 0.000029..0.000031)
    }

    @Test
    fun timezoneConsistencyDetectsMatchAndConflict() {
        // San Francisco (-122.42° ≈ UTC-8) with UTC-8 system timezone -> CONSISTENT
        val sfMatch = SpoofSanitizers.checkTimezoneConsistency(longitude = -122.4194, deviceUtcOffsetHours = -8.0)
        assertEquals(ConsistencyLevel.CONSISTENT, sfMatch.level)

        // Tokyo (139.65° ≈ UTC+9) with UTC+8 system timezone -> CONSISTENT (1h delta)
        val tokyoNear = SpoofSanitizers.checkTimezoneConsistency(longitude = 139.6503, deviceUtcOffsetHours = 8.0)
        assertEquals(ConsistencyLevel.CONSISTENT, tokyoNear.level)

        // San Francisco (-122.42° ≈ UTC-8) with UTC+8 (China) -> CONFLICT (8h delta across dateline)
        val sfVsChina = SpoofSanitizers.checkTimezoneConsistency(longitude = -122.4194, deviceUtcOffsetHours = 8.0)
        assertEquals(ConsistencyLevel.CONFLICT, sfVsChina.level)
    }

    @Test
    fun closestPresetMatchesDeviceTimezone() {
        val tokyoTz = TimeZone.getTimeZone("Asia/Tokyo")
        val presetJp = LocationPresets.closestToTimeZone(tokyoTz)
        assertEquals("tokyo", presetJp.id)

        val laTz = TimeZone.getTimeZone("America/Los_Angeles")
        val presetUs = LocationPresets.closestToTimeZone(laTz)
        assertEquals("san_francisco", presetUs.id)
    }
}
