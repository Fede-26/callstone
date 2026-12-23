package top.zotti.callstone.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import top.zotti.callstone.engine.protocol.Position

class BeaconsTest {
    private val minute = 60_000L
    private val place = Fix(45.50255, 9.12345, 0)
    private val walk = Beacon(Beacon.Mode.WALK, 0, "/[", "")
    private val car = Beacon(Beacon.Mode.CAR, 0, "/>", "")

    private fun report(hidden: Int, fix: Fix = place, comment: String = "") =
        String(Beacon(Beacon.Mode.WALK, hidden, "/[", comment).report(fix))

    /** Beacons that just sent [fix] at time 0. */
    private fun started(plan: Beacon, fix: Fix = place) = Beacons().apply {
        this.plan = plan
        this.fix = fix
        left(due(0)!!, 0)
    }

    @Test
    fun `writes the position and hides digits`() {
        assertEquals("=4530.15N/00907.41E[Hi", report(0, comment = "Hi"))
        assertEquals("=4530.1 N/00907.4 E[", report(1))
        assertEquals("=4530.  N/00907.  E[", report(2))
        assertEquals("=453 .  N/0090 .  E[", report(3))
        assertEquals("=3352.50S/15112.60W[", report(0, Fix(-33.875, -151.21, 0)))
        // 59.999 minutes are a whole degree.
        assertEquals("=4600.00N/00900.00E[", report(0, Fix(45.99999, 8.99999, 0)))
    }

    @Test
    fun `the area contains the place`() {
        for (hidden in 0..3) {
            val read = Position.parse(report(hidden).drop(1))!!
            assertEquals(hidden, read.ambiguity)
            val half = doubleArrayOf(0.005, 0.05, 0.5, 5.0)[hidden] / 60 + 1e-9
            assertEquals(place.latitude, read.latitude, half)
            assertEquals(place.longitude, read.longitude, half)
        }
    }

    @Test
    fun `tells course and speed only with the exact position`() {
        val moving = place.copy(speedKmh = 92.6, course = 0)
        assertEquals("=4530.15N/00907.41E[360/050", report(0, moving))
        assertEquals("=4530.1 N/00907.4 E[", report(1, moving))
        assertEquals("=4530.15N/00907.41E[", report(0, moving.copy(speedKmh = 2.0)))
    }

    @Test
    fun `sends nothing without a plan, and a new plan at once`() {
        val beacons = Beacons()
        beacons.fix = place
        assertNull(beacons.due(0))
        beacons.plan = walk
        assertNull(beacons.due(0))
        beacons.fix = place
        assertNotNull(beacons.due(0))
        beacons.left(place, 0)
        beacons.plan = walk.copy()
        assertNull(beacons.due(minute))
    }

    @Test
    fun `a fixed station repeats every half hour`() {
        val beacons = Beacons().apply { plan = Beacon(Beacon.Mode.FIXED, 2, "/-", "", place) }
        assertEquals(place, beacons.due(0))
        beacons.left(place, 0)
        assertNull(beacons.due(30 * minute - 1))
        assertNotNull(beacons.due(30 * minute))
    }

    @Test
    fun `a walker repeats sooner after moving`() {
        val beacons = started(walk)
        // About 220 metres north.
        beacons.fix = place.copy(latitude = 45.50455, time = 10 * minute)
        assertNull(beacons.due(10 * minute - 1))
        assertNotNull(beacons.due(10 * minute))
        // The error of the GPS is not a movement.
        beacons.fix = place.copy(latitude = 45.50455, time = 10 * minute, accuracyM = 300.0)
        assertNull(beacons.due(10 * minute))
        beacons.fix = place.copy(time = 30 * minute)
        assertNotNull(beacons.due(30 * minute))
    }

    @Test
    fun `never sends an old or vague position`() {
        val beacons = Beacons().apply { plan = walk }
        beacons.fix = place
        assertNull(beacons.due(3 * minute))
        beacons.fix = place.copy(accuracyM = 501.0)
        assertNull(beacons.due(0))
    }

    @Test
    fun `a car repeats by speed`() {
        val beacons = started(car, place.copy(speedKmh = 100.0, course = 90))
        fun due(seconds: Int, speed: Double) = beacons.run {
            fix = place.copy(speedKmh = speed, course = 90, time = seconds * 1000L)
            due(seconds * 1000L) != null
        }
        assertEquals(listOf(false, true), listOf(due(59, 130.0), due(60, 130.0)))
        assertEquals(listOf(false, true), listOf(due(119, 50.0), due(120, 50.0)))
        assertEquals(listOf(false, true), listOf(due(1199, 0.0), due(1200, 0.0)))
    }

    @Test
    fun `a car repeats after a bend`() {
        val beacons = started(car, place.copy(speedKmh = 50.0, course = 350))
        fun due(seconds: Int, course: Int, speed: Double = 50.0) = beacons.run {
            fix = place.copy(speedKmh = speed, course = course, time = seconds * 1000L)
            due(seconds * 1000L) != null
        }
        // At 50 km/h the threshold is 17.7 degrees.
        assertEquals(false, due(15, 7))
        assertEquals(true, due(15, 8))
        assertEquals(false, due(14, 90))
        assertEquals(false, due(15, 90, speed = 4.0))
    }
}
