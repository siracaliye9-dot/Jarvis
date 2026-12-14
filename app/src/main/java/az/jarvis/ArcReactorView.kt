package az.jarvis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Jarvis-in "üzü": animasiyalı arc reactor.
 * IDLE – yavaş nəfəs alır, LISTENING – səsə görə titrəyir,
 * THINKING – sürətlə fırlanır, SPEAKING – dalğalanır.
 */
class ArcReactorView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

    var mode: Mode = Mode.IDLE
        set(value) { field = value; invalidate() }

    /** Mikrofon səs səviyyəsi 0..1 */
    var level = 0f

    private val cyan = 0xFF00D4FF.toInt()
    private val white = 0xFFE6FBFF.toInt()
    private val amber = 0xFFFFB347.toInt()

    private val startTime = SystemClock.uptimeMillis()
    private var smooth = 0f
    private val rect = RectF()
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun alpha(color: Int, a: Float): Int =
        (color and 0x00FFFFFF) or ((a.coerceIn(0f, 1f) * 255).toInt() shl 24)

    private fun mix(a: Int, b: Int, f: Float): Int {
        val t = f.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        )
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val t = (SystemClock.uptimeMillis() - startTime) / 1000f
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f * 0.94f
        if (r <= 0f) return

        smooth += (level - smooth) * 0.25f
        val speed = when (mode) {
            Mode.THINKING -> 3.2f
            Mode.LISTENING -> 1.4f
            Mode.SPEAKING -> 1.0f
            Mode.IDLE -> 0.45f
        }
        val pulse = when (mode) {
            Mode.IDLE -> 0.5f + 0.5f * sin(t * 1.6f)
            Mode.LISTENING -> 0.25f + smooth * 0.75f
            Mode.THINKING -> 0.5f + 0.5f * sin(t * 7f)
            Mode.SPEAKING -> 0.4f + 0.6f * abs(sin(t * 9f) * sin(t * 3.3f))
        }
        // düşünəndə rəng bir az qızılı çalır
        val accent = if (mode == Mode.THINKING) mix(cyan, amber, 0.35f + 0.25f * sin(t * 2f)) else cyan

        // 1) arxa parıltı
        fill.shader = RadialGradient(
            cx, cy, r,
            intArrayOf(alpha(accent, 0.30f + 0.30f * pulse), alpha(accent, 0.06f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, r, fill)

        // 2) xarici bölgü xətləri (saat kimi)
        stroke.strokeWidth = r * 0.012f
        val tickRot = Math.toRadians((t * 8f * speed).toDouble())
        for (i in 0 until 72) {
            val a = tickRot + i * Math.PI * 2 / 72
            val big = i % 6 == 0
            stroke.color = alpha(accent, if (big) 0.85f else 0.35f)
            val r1 = r * (if (big) 0.86f else 0.90f)
            val r2 = r * 0.95f
            c.drawLine(
                cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(),
                cx + (cos(a) * r2).toFloat(), cy + (sin(a) * r2).toFloat(), stroke
            )
        }

        // 3) fırlanan seqmentli halqalar
        ring(c, cx, cy, r * 0.80f, t * 35f * speed, 6, 16f, r * 0.030f, alpha(accent, 0.95f))
        ring(c, cx, cy, r * 0.70f, -t * 55f * speed, 3, 40f, r * 0.055f, alpha(accent, 0.45f))
        ring(c, cx, cy, r * 0.60f, t * 90f * speed, 16, 9f, r * 0.018f, alpha(white, 0.75f))

        // 4) düşünəndə orbitdə fırlanan nöqtələr
        if (mode == Mode.THINKING) {
            fill.shader = null
            for (k in 0 until 3) {
                val a = Math.toRadians((t * 260f + k * 120f).toDouble())
                fill.color = alpha(white, 0.95f)
                c.drawCircle(cx + (cos(a) * r * 0.70f).toFloat(), cy + (sin(a) * r * 0.70f).toFloat(), r * 0.035f, fill)
            }
        }

        // 5) danışanda dalğa zolaqları
        if (mode == Mode.SPEAKING || mode == Mode.LISTENING) {
            stroke.strokeWidth = r * 0.022f
            stroke.color = alpha(white, 0.85f)
            val n = 48
            for (i in 0 until n) {
                val a = i * Math.PI * 2 / n
                val amp = if (mode == Mode.SPEAKING)
                    0.3f + 0.7f * abs(sin(t * 8f + i * 0.7f) * cos(t * 2.3f + i * 0.31f))
                else smooth * (0.4f + 0.6f * abs(sin(t * 12f + i * 1.3f)))
                val r1 = r * 0.43f
                val r2 = r1 + r * 0.10f * amp
                c.drawLine(
                    cx + (cos(a) * r1).toFloat(), cy + (sin(a) * r1).toFloat(),
                    cx + (cos(a) * r2).toFloat(), cy + (sin(a) * r2).toFloat(), stroke
                )
            }
        }

        // 6) nüvə (ürək)
        val coreR = r * (0.30f + 0.07f * pulse)
        fill.shader = RadialGradient(
            cx, cy, coreR,
            intArrayOf(white, alpha(accent, 0.95f), alpha(accent, 0.25f), Color.TRANSPARENT),
            floatArrayOf(0f, 0.35f, 0.75f, 1f), Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, coreR, fill)
        fill.shader = null
        stroke.strokeWidth = r * 0.015f
        stroke.color = alpha(white, 0.9f)
        c.drawCircle(cx, cy, r * 0.22f, stroke)

        postInvalidateOnAnimation()
    }

    private fun ring(
        c: Canvas, cx: Float, cy: Float, radius: Float, rotation: Float,
        segments: Int, gapDeg: Float, width: Float, color: Int
    ) {
        stroke.strokeWidth = width
        stroke.color = color
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        val step = 360f / segments
        for (i in 0 until segments) {
            c.drawArc(rect, rotation + i * step, step - gapDeg, false, stroke)
        }
    }
}
