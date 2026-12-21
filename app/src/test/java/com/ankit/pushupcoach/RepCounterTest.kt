package com.ankit.pushupcoach

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RepCounterTest {

    private fun frame(t: Long, angle: Double, hipDev: Double = 0.0, flare: Double = 0.3) =
        PoseFrame(t, angle, 0.4f, 0.5f, hipDev, flare, 0.95f)

    /** Feed one full rep: up -> down to [minAngle] -> up, ~1.6s total. */
    private fun feedRep(c: RepCounter, startMs: Long, minAngle: Double): List<RepEvent> {
        val events = mutableListOf<RepEvent>()
        val angles = listOf(170.0, 165.0, 150.0, 130.0, 112.0, minAngle, minAngle + 4,
            112.0, 130.0, 150.0, 165.0, 172.0)
        angles.forEachIndexed { i, a ->
            events += c.onFrame(frame(startMs + i * 140L, a))
        }
        return events
    }

    @Test
    fun cleanRepsAreCounted() {
        val c = RepCounter()
        feedRep(c, 0, 82.0)
        feedRep(c, 2500, 88.0)
        feedRep(c, 5000, 90.0)
        assertEquals(3, c.totalReps)
        assertEquals(3, c.cleanReps)
        assertEquals(0, c.halfReps)
        assertTrue(c.averageFormScore in 70..100)
    }

    @Test
    fun halfRepsAreNotClean() {
        val c = RepCounter()
        feedRep(c, 0, 112.0)
        assertEquals(1, c.totalReps)
        assertEquals(0, c.cleanReps)
        assertEquals(1, c.halfReps)
    }

    @Test
    fun shallowBouncesAreNotCounted() {
        val c = RepCounter()
        // Dips only to 140 degrees: never a rep.
        listOf(170.0, 160.0, 148.0, 140.0, 148.0, 162.0, 172.0)
            .forEachIndexed { i, a -> c.onFrame(frame(i * 160L, a)) }
        assertEquals(0, c.totalReps)
    }

    @Test
    fun jitterAtTopDoesNotDoubleCount() {
        val c = RepCounter()
        feedRep(c, 0, 85.0)
        // Wobble around the top position after the rep.
        listOf(168.0, 158.0, 166.0, 156.0, 170.0, 160.0, 172.0)
            .forEachIndexed { i, a -> c.onFrame(frame(2000 + i * 120L, a)) }
        assertEquals(1, c.totalReps)
    }

    @Test
    fun lowVisibilityFramesAreIgnored() {
        val c = RepCounter()
        val angles = listOf(170.0, 130.0, 85.0, 130.0, 172.0)
        angles.forEachIndexed { i, a ->
            c.onFrame(PoseFrame(i * 300L, a, 0.4f, 0.5f, 0.0, 0.3, 0.1f))
        }
        assertEquals(0, c.totalReps)
    }

    @Test
    fun hipSagProducesCueAndLowerScore() {
        val angles = listOf(170.0, 150.0, 125.0, 100.0, 85.0, 100.0, 130.0, 155.0, 172.0)
        val good = RepCounter()
        angles.forEachIndexed { i, a -> good.onFrame(frame(i * 200L, a)) }
        val saggy = RepCounter()
        val events = mutableListOf<RepEvent>()
        angles.forEachIndexed { i, a ->
            events += saggy.onFrame(frame(i * 200L, a, hipDev = 22.0))
        }
        assertTrue(events.any { it is RepEvent.Cue && it.issue == FormIssue.HIPS_SAG })
        assertTrue(saggy.averageFormScore < good.averageFormScore)
    }

    @Test
    fun angleMathIsCorrect() {
        // Right angle at elbow.
        val a = angleDeg(Pt(0f, 0f), Pt(1f, 0f), Pt(1f, 1f))
        assertEquals(90.0, a, 0.5)
        // Straight arm.
        val straight = angleDeg(Pt(0f, 0f), Pt(1f, 0f), Pt(2f, 0f))
        assertEquals(180.0, straight, 0.5)
    }
}
