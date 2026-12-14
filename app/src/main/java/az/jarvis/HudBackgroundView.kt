package az.jarvis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sirli fon: qaranlıq dərinlik, sönük HUD şəbəkəsi, üzən işıq zərrəcikləri,
 * yavaş skan xətti və kənarlarda qaranlıq (vinyet).
 */
class HudBackgroundView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Dust(var x: Float, var y: Float, val speed: Float, val size: Float, val phase: Float, val violet: Boolean)

    private val start = SystemClock.uptimeMillis()
    private val dust = mutableListOf<Dust>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 1f }
    private var bg: LinearGradient? = null
    private var vignette: RadialGradient? = null
    private var lastFrame = 0L

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        bg = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF020309.toInt(), 0xFF050B1A.toInt(), 0xFF0A0618.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        vignette = RadialGradient(w / 2f, h * 0.35f, max(w, h) * 0.75f,
            intArrayOf(Color.TRANSPARENT, 0xAA000000.toInt()), floatArrayOf(0.45f, 1f), Shader.TileMode.CLAMP)
        dust.clear()
        val r = Random(7)
        repeat(70) {
            dust += Dust(r.nextFloat() * w, r.nextFloat() * h, 6f + r.nextFloat() * 22f,
                0.8f + r.nextFloat() * 2.2f, r.nextFloat() * 6.28f, r.nextFloat() < 0.25f)
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val now = SystemClock.uptimeMillis()
        val t = (now - start) / 1000f
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1000f).coerceAtMost(0.1f)
        lastFrame = now
        val w = width.toFloat()
        val h = height.toFloat()

        // dərinlik
        paint.shader = bg
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // sönük HUD şəbəkəsi
        val step = 36f * resources.displayMetrics.density
        line.color = 0x0C00D4FF
        var x = 0f
        while (x < w) { c.drawLine(x, 0f, x, h, line); x += step }
        var y = 0f
        while (y < h) { c.drawLine(0f, y, w, y, line); y += step }

        // üzən işıq zərrəcikləri
        for (d in dust) {
            d.y -= d.speed * dt
            if (d.y < -10f) { d.y = h + 10f; d.x = Random.nextFloat() * w }
            val a = 0.15f + 0.55f * (0.5f + 0.5f * sin(t * 1.3f + d.phase))
            val base = if (d.violet) 0x8A5CFF else 0x00D4FF
            paint.color = base or ((a * 255).toInt() shl 24)
            c.drawCircle(d.x + sin(t * 0.6f + d.phase) * 6f, d.y, d.size, paint)
        }

        // yavaş enən skan xətti
        val scanY = (t * 0.12f % 1f) * h
        paint.shader = LinearGradient(0f, scanY - 60f, 0f, scanY,
            intArrayOf(Color.TRANSPARENT, 0x2200D4FF), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, scanY - 60f, w, scanY, paint)
        paint.shader = null
        line.color = 0x5500D4FF
        c.drawLine(0f, scanY, w, scanY, line)

        // vinyet
        paint.shader = vignette
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        postInvalidateDelayed(33) // ~30 kadr/san — batareyaya qənaət
    }
}
