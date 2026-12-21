package com.ankit.pushupcoach

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** MediaPipe PoseLandmarker landmark indices (33 landmarks). */
object PoseIdx {
    const val NOSE = 0
    const val LEFT_SHOULDER = 11
    const val RIGHT_SHOULDER = 12
    const val LEFT_ELBOW = 13
    const val RIGHT_ELBOW = 14
    const val LEFT_WRIST = 15
    const val RIGHT_WRIST = 16
    const val LEFT_HIP = 23
    const val RIGHT_HIP = 24
    const val LEFT_KNEE = 25
    const val RIGHT_KNEE = 26
    const val LEFT_ANKLE = 27
    const val RIGHT_ANKLE = 28

    /** Skeleton connections drawn over the camera preview. */
    val CONNECTIONS: List<Pair<Int, Int>> = listOf(
        11 to 12, 11 to 13, 13 to 15, 12 to 14, 14 to 16,
        11 to 23, 12 to 24, 23 to 24,
        23 to 25, 25 to 27, 27 to 29, 29 to 31, 27 to 31,
        24 to 26, 26 to 28, 28 to 30, 30 to 32, 28 to 32,
        0 to 11, 0 to 12,
        15 to 17, 15 to 19, 15 to 21, 16 to 18, 16 to 20, 16 to 22
    )
}

data class Pt(val x: Float, val y: Float, val visibility: Float = 1f)

/** Angle at [b] formed by a-b-c, in degrees (0..180). */
fun angleDeg(a: Pt, b: Pt, c: Pt): Double {
    val v1x = (a.x - b.x).toDouble(); val v1y = (a.y - b.y).toDouble()
    val v2x = (c.x - b.x).toDouble(); val v2y = (c.y - b.y).toDouble()
    val cross = v1x * v2y - v1y * v2x
    val dot = v1x * v2x + v1y * v2y
    return Math.toDegrees(abs(atan2(cross, dot)))
}

/**
 * Signed deviation of the hip from the shoulder->ankle line.
 * Positive = hips sagging below the line, negative = hips piked above it.
 * Returned in degrees-like units scaled by body length.
 */
fun hipDeviationDeg(shoulder: Pt, hip: Pt, ankle: Pt): Double {
    val dx = (ankle.x - shoulder.x).toDouble()
    val dy = (ankle.y - shoulder.y).toDouble()
    val len = hypot(dx, dy)
    if (len < 1e-6) return 0.0
    // Perpendicular distance of hip from the line, normalised by body length.
    val dist = ((hip.x - shoulder.x) * dy - (hip.y - shoulder.y) * dx) / len
    // Image y grows downwards; sign chosen so sagging hips read positive
    // for a body roughly horizontal in frame, either facing direction.
    val facing = if (dx >= 0) 1.0 else -1.0
    return -dist / len * 180.0 * facing
}

enum class FormIssue { HIPS_SAG, HIPS_PIKE, ELBOWS_FLARE, TOO_SHALLOW, TOO_FAST, TOO_SLOW, HEAD_DROP }

data class PoseFrame(
    val timestampMs: Long,
    val elbowAngle: Double,
    val shoulderY: Float,
    val hipY: Float,
    val hipDeviation: Double,
    val elbowFlare: Double, // 0 = tucked, 1 = fully flared
    val visibility: Float
)

sealed interface RepEvent {
    data class RepCompleted(
        val clean: Boolean,
        val formScore: Int,
        val minElbowAngle: Double,
        val durationMs: Long,
        val issues: Set<FormIssue>
    ) : RepEvent

    data class PhaseChanged(val isDown: Boolean) : RepEvent
    data class Cue(val issue: FormIssue) : RepEvent
}

/**
 * Push-up rep counting state machine.
 *
 * A rep starts from the UP position (elbows near straight), descends, and is
 * counted when the user returns to UP. It is a CLEAN rep only if the elbows
 * bent to [cleanDownAngle] or deeper; a shallower descent that still passes
 * [halfDownAngle] counts as a HALF rep; anything shallower is not counted.
 * Smoothing, minimum rep duration and a post-rep debounce stop jitter and
 * double counting.
 */
class RepCounter(
    private val upAngle: Double = 152.0,
    private val cleanDownAngle: Double = 95.0,
    private val halfDownAngle: Double = 125.0,
    private val descentStartAngle: Double = 138.0
) {
    var totalReps = 0; private set
    var cleanReps = 0; private set
    var halfReps = 0; private set
    val formScores = mutableListOf<Int>()
    var isDown = false; private set
    var currentElbowAngle: Double = 180.0; private set

    private var smoothedAngle: Double? = null
    private var lastFrameMs: Long = 0L
    private var armed = false               // seen a proper UP position
    private var descending = false
    private var descentStartMs = 0L
    private var minAngleThisRep = 180.0
    private var maxHipDevThisRep = 0.0
    private var minHipDevThisRep = 0.0
    private var maxFlareThisRep = 0.0
    private var lastRepEndMs = 0L
    private var lastCueMs = mutableMapOf<FormIssue, Long>()

    fun reset() {
        totalReps = 0; cleanReps = 0; halfReps = 0
        formScores.clear()
        isDown = false; smoothedAngle = null; lastFrameMs = 0L; armed = false; descending = false
        minAngleThisRep = 180.0; lastRepEndMs = 0L; lastCueMs.clear()
    }

    fun onFrame(frame: PoseFrame): List<RepEvent> {
        if (frame.visibility < 0.35f) return emptyList()
        val events = mutableListOf<RepEvent>()

        // Time-aware exponential smoothing: kills landmark jitter at
        // per-frame rates without lagging behind real movement.
        val prev = smoothedAngle
        val dt = if (lastFrameMs == 0L) 33L else (frame.timestampMs - lastFrameMs).coerceIn(1, 500)
        lastFrameMs = frame.timestampMs
        val alpha = (1.0 - kotlin.math.exp(-dt / 70.0)).coerceIn(0.25, 0.9)
        val angle = if (prev == null) frame.elbowAngle
        else prev + alpha * (frame.elbowAngle - prev)
        smoothedAngle = angle
        currentElbowAngle = angle

        val now = frame.timestampMs

        if (!descending) {
            if (angle >= upAngle) armed = true
            if (armed && angle < descentStartAngle && now - lastRepEndMs > 350) {
                descending = true
                descentStartMs = now
                minAngleThisRep = angle
                maxHipDevThisRep = frame.hipDeviation
                minHipDevThisRep = frame.hipDeviation
                maxFlareThisRep = frame.elbowFlare
            }
        } else {
            minAngleThisRep = min(minAngleThisRep, angle)
            maxHipDevThisRep = max(maxHipDevThisRep, frame.hipDeviation)
            minHipDevThisRep = min(minHipDevThisRep, frame.hipDeviation)
            maxFlareThisRep = max(maxFlareThisRep, frame.elbowFlare)

            val nowDown = angle <= halfDownAngle
            if (nowDown != isDown) {
                isDown = nowDown
                events += RepEvent.PhaseChanged(isDown)
            }

            // Live form cues while the rep is happening (throttled).
            cueIfDue(FormIssue.HIPS_SAG, frame.hipDeviation > 14.0, now)?.let { events += it }
            cueIfDue(FormIssue.HIPS_PIKE, frame.hipDeviation < -16.0, now)?.let { events += it }
            cueIfDue(FormIssue.ELBOWS_FLARE, frame.elbowFlare > 0.78, now)?.let { events += it }

            if (angle >= upAngle) {
                val duration = now - descentStartMs
                descending = false
                isDown = false
                if (duration >= 550) {
                    val clean = minAngleThisRep <= cleanDownAngle
                    val half = !clean && minAngleThisRep <= halfDownAngle
                    if (clean || half) {
                        totalReps++
                        if (clean) cleanReps++ else halfReps++
                        lastRepEndMs = now
                        val issues = mutableSetOf<FormIssue>()
                        if (!clean) issues += FormIssue.TOO_SHALLOW
                        if (maxHipDevThisRep > 14.0) issues += FormIssue.HIPS_SAG
                        if (minHipDevThisRep < -16.0) issues += FormIssue.HIPS_PIKE
                        if (maxFlareThisRep > 0.78) issues += FormIssue.ELBOWS_FLARE
                        if (duration < 900) issues += FormIssue.TOO_FAST
                        if (duration > 4500) issues += FormIssue.TOO_SLOW
                        val score = formScore(minAngleThisRep, duration)
                        formScores += score
                        events += RepEvent.RepCompleted(clean, score, minAngleThisRep, duration, issues)
                    } else {
                        cueIfDue(FormIssue.TOO_SHALLOW, true, now, force = true)?.let { events += it }
                    }
                }
                minAngleThisRep = 180.0
            }
        }
        return events
    }

    private fun cueIfDue(
        issue: FormIssue, active: Boolean, now: Long, force: Boolean = false
    ): RepEvent.Cue? {
        if (!active) return null
        val last = lastCueMs[issue] ?: -10000L
        if (!force && now - last < 4000) return null
        lastCueMs[issue] = now
        return RepEvent.Cue(issue)
    }

    private fun formScore(minAngle: Double, durationMs: Long): Int {
        var score = 100.0
        // Depth: 90 degrees or deeper is full marks.
        if (minAngle > 90) score -= (minAngle - 90) * 0.9
        // Body line.
        score -= max(0.0, maxHipDevThisRep - 8.0) * 1.1
        score -= max(0.0, -minHipDevThisRep - 10.0) * 0.9
        // Elbow flare.
        if (maxFlareThisRep > 0.6) score -= (maxFlareThisRep - 0.6) * 35.0
        // Tempo: ideal rep 1.2s..3.5s.
        if (durationMs < 1200) score -= (1200 - durationMs) / 60.0
        if (durationMs > 3500) score -= (durationMs - 3500) / 250.0
        return score.toInt().coerceIn(5, 100)
    }

    val averageFormScore: Int
        get() = if (formScores.isEmpty()) 0 else formScores.average().toInt()
}
