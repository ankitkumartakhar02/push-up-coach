package com.ankit.pushupcoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View

/**
 * Draws pose landmarks + skeleton exactly over the camera preview.
 *
 * The analysis bitmap is rotated upright and mirrored (front camera) before
 * inference, so landmark coordinates live in the same visual space as the
 * PreviewView. This view maps normalized landmark coordinates into view
 * coordinates using the same FILL_CENTER (center-crop) transform PreviewView
 * uses, so points sit on the body instead of drifting.
 */
class OverlayView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    @Volatile var landmarks: List<Pt> = emptyList()
    @Volatile var imageWidth: Int = 0
    @Volatile var imageHeight: Int = 0
    @Volatile var isDownPhase: Boolean = false

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E676")
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
    }
    private val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val jointRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E676")
        style = Paint.Style.STROKE
        strokeWidth = 4f
    }
    private val keyJointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD740")
        style = Paint.Style.FILL
    }

    fun setPose(points: List<Pt>, imgW: Int, imgH: Int, down: Boolean) {
        landmarks = points
        imageWidth = imgW
        imageHeight = imgH
        isDownPhase = down
        postInvalidateOnAnimation()
    }

    fun clearPose() {
        landmarks = emptyList()
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pts = landmarks
        if (pts.size < 33 || imageWidth == 0 || imageHeight == 0) return

        // FILL_CENTER transform, identical to PreviewView's default scale type.
        val scale = maxOf(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
        val dx = (width - imageWidth * scale) / 2f
        val dy = (height - imageHeight * scale) / 2f
        fun mapX(nx: Float) = dx + nx * imageWidth * scale
        fun mapY(ny: Float) = dy + ny * imageHeight * scale

        linePaint.color = if (isDownPhase) Color.parseColor("#FFD740")
        else Color.parseColor("#00E676")

        for ((a, b) in PoseIdx.CONNECTIONS) {
            val pa = pts[a]; val pb = pts[b]
            if (pa.visibility < 0.3f || pb.visibility < 0.3f) continue
            canvas.drawLine(mapX(pa.x), mapY(pa.y), mapX(pb.x), mapY(pb.y), linePaint)
        }
        val keyJoints = setOf(
            PoseIdx.LEFT_SHOULDER, PoseIdx.RIGHT_SHOULDER,
            PoseIdx.LEFT_ELBOW, PoseIdx.RIGHT_ELBOW,
            PoseIdx.LEFT_WRIST, PoseIdx.RIGHT_WRIST,
            PoseIdx.LEFT_HIP, PoseIdx.RIGHT_HIP,
            PoseIdx.LEFT_KNEE, PoseIdx.RIGHT_KNEE,
            PoseIdx.LEFT_ANKLE, PoseIdx.RIGHT_ANKLE
        )
        pts.forEachIndexed { i, p ->
            if (p.visibility < 0.3f) return@forEachIndexed
            val x = mapX(p.x); val y = mapY(p.y)
            if (i in keyJoints) {
                canvas.drawCircle(x, y, 13f, keyJointPaint)
                canvas.drawCircle(x, y, 13f, jointRingPaint)
            } else {
                canvas.drawCircle(x, y, 7f, jointPaint)
            }
        }
    }
}
