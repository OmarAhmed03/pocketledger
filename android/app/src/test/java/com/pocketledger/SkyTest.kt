package com.pocketledger

import com.pocketledger.data.Cities
import com.pocketledger.data.Prayer
import com.pocketledger.data.PrayerTimes
import com.pocketledger.ui.Sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** The picture over the prayer times has to hold for every day of the year, not only the one it was drawn for. */
class SkyTest {
    private val cairo = ZoneId.of("Africa/Cairo")
    private fun times(date: LocalDate) = PrayerTimes.compute(date, Cities.of("cairo"), cairo)

    @Test fun sunriseIsCloseToTheRealOne() {
        // 3 January 2027 in Cairo: 6:51.
        assertEquals(411, Sky(times(LocalDate.of(2027, 1, 3)), true).sunrise, 2)
    }

    @Test fun holdsAllYear() {
        for (d in 0L until 365L) {
            val t = times(LocalDate.of(2027, 1, 1).plusDays(d)); val sky = Sky(t, true)
            val day = "day $d"
            assertTrue(day, sky.sunrise in t.getValue(Prayer.FAJR) + 40..t.getValue(Prayer.DHUHR) - 240)
            // The sun is highest at noon, and on the horizon line at sunrise and sunset.
            assertTrue(day, sky.at(t.getValue(Prayer.DHUHR).toFloat()).y < 176f)
            assertEquals(day, 238f, sky.at(t.getValue(Prayer.MAGHRIB).toFloat()).y, 1f)
            assertEquals(day, 1f, sky.night(t.getValue(Prayer.ISHA) + 20f), 0.15f)
            assertEquals(day, 0f, sky.night(t.getValue(Prayer.ASR).toFloat()), 0f)
            // Every prayer stays inside the picture and after the one before it.
            val x = Prayer.all.map { sky.at(t.getValue(it).toFloat()).x }
            assertTrue(day, x.all { it in 20f..380f } && x == x.sortedDescending())
            for (m in 0..1440 step 10) sky.colors(m.toFloat())
        }
    }

    @Test fun timeRunsTheOtherWayInEnglish() {
        val t = times(LocalDate.of(2027, 1, 3)); val fajr = t.getValue(Prayer.FAJR).toFloat()
        assertEquals(400f, Sky(t, true).at(fajr).x + Sky(t, false).at(fajr).x, 0.01f)
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) = assertTrue("$actual", kotlin.math.abs(expected - actual) <= within)
}
