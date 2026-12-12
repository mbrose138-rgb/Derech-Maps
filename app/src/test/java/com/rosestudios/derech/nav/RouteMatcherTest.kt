package com.rosestudios.derech.nav

import com.rosestudios.derech.data.Geo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RouteMatcherTest {
    // A 2 km road going north (points every 20 m), like a real route shape
    private val start = Geo(53.48, -2.24)
    private fun north(m: Double) = Geo(start.lat + m / 111_320.0, start.lon)
    private val straight = (0..100).map { north(it * 20.0) }

    @Test fun followsNoisyGpsSmoothly() {
        val m = RouteMatcher(straight)
        val rnd = Random(1)
        var last = 0.0
        for (s in 0..150) {
            val truth = s * 10.0
            val fix = Geo(north(truth).lat + rnd.nextDouble(-8.0, 8.0) / 111_320.0, start.lon + rnd.nextDouble(-8.0, 8.0) / 70_000.0)
            val r = m.update(fix, 8f)
            assertTrue("went backwards at $s", r.alongM >= last - 20)
            assertTrue("far from truth at $s: ${r.alongM} vs $truth", kotlin.math.abs(r.alongM - truth) < 25)
            assertFalse("arrived too early at $s", r.arrived)
            last = r.alongM
        }
    }

    @Test fun oneBadFixDoesNotJumpToTheEnd() {
        val m = RouteMatcher(straight)
        for (s in 0..20) m.update(north(s * 10.0), 6f)       // 200 m in
        val bad = m.update(north(1990.0), 12f)                 // one wild reading at the destination
        assertTrue("jumped to ${bad.alongM}", bad.alongM < 260)
        assertFalse(bad.arrived)
        val back = m.update(north(215.0), 6f)
        assertTrue(kotlin.math.abs(back.alongM - 215) < 15)
    }

    @Test fun roughFixesDoNotMoveYou() {
        val m = RouteMatcher(straight)
        for (s in 0..10) m.update(north(s * 10.0), 6f)        // 100 m in
        repeat(5) { val r = m.update(north(1500.0), 900f); assertFalse(r.trusted); assertTrue(r.alongM < 120); assertFalse(r.arrived) }
    }

    @Test fun realJumpIsBelievedAfterAFewFixes() {
        val m = RouteMatcher(straight)
        m.update(north(0.0), 5f)
        // Phone was asleep: you are really 800 m on
        var r = m.update(north(800.0), 5f); assertTrue(r.alongM < 100)
        r = m.update(north(810.0), 5f)
        r = m.update(north(820.0), 5f)
        assertTrue("never caught up: ${r.alongM}", kotlin.math.abs(r.alongM - 820) < 20)
    }

    @Test fun arrivesOnlyAtTheEndWithGoodFixes() {
        val m = RouteMatcher(straight)
        for (s in 0..196) assertFalse(m.update(north(s * 10.0), 5f).arrived)
        assertFalse(m.update(north(1995.0), 5f).arrived)   // one fix there: not yet
        assertTrue(m.update(north(1998.0), 5f).arrived)    // two in a row: arrived
    }

    @Test fun roundTripStartIsNotTheEnd() {
        // Out 1 km and back to the start: the start and end are the same place
        val loop = (0..50).map { north(it * 20.0) } + (49 downTo 0).map { Geo(north(it * 20.0).lat, start.lon + 0.0001) }
        val m = RouteMatcher(loop)
        repeat(5) { val r = m.update(start, 5f); assertTrue(r.alongM < 50); assertFalse(r.arrived) }
        assertEquals(0, m.index)
    }
}
