
package com.davi.jarvis.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kotlin.math.sin
import kotlin.random.Random

class StarfieldBackground : Drawable() {

    private data class Star(
        var x: Float,
        var y: Float,
        val speed: Float,
        val drift: Float,
        val size: Float,
        val phase: Float
    )

    private val random = Random.Default
    private val stars = ArrayList<Star>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastFrame = 0L

    private val frame = Runnable {
        invalidateSelf()
    }

    init {
        repeat(180) {
            stars.add(createStar())
        }
    }

    private fun createStar(): Star {
        return Star(
            x = random.nextFloat(),
            y = random.nextFloat(),
            speed = 0.025f + random.nextFloat() * 0.11f,
            drift = -0.018f + random.nextFloat() * 0.036f,
            size = 0.7f + random.nextFloat() * 1.8f,
            phase = random.nextFloat() * 6.28f
        )
    }

    override fun draw(canvas: Canvas) {
        val area = bounds
        if (area.width() <= 0 || area.height() <= 0) return

        val now = SystemClock.uptimeMillis()
        val delta = if (lastFrame == 0L) {
            0.016f
        } else {
            ((now - lastFrame) / 1000f).coerceIn(0f, 0.05f)
        }

        lastFrame = now

        val width = area.width().toFloat()
        val height = area.height().toFloat()

        val save = canvas.save()
        canvas.translate(area.left.toFloat(), area.top.toFloat())

        canvas.drawColor(Color.rgb(2, 5, 15))

        for (star in stars) {
            star.y += star.speed * delta
            star.x += star.drift * delta

            if (
                star.y > 1.03f ||
                star.x < -0.03f ||
                star.x > 1.03f
            ) {
                star.x = random.nextFloat()
                star.y = -0.02f
            }

            val twinkle = (
                0.55f + 0.45f *
                sin(now / 500.0 + star.phase).toFloat()
            )

            val alpha = (100 + 155 * twinkle)
                .toInt()
                .coerceIn(0, 255)

            val x = star.x * width
            val y = star.y * height

            paint.color = Color.WHITE
            paint.alpha = alpha

            canvas.drawCircle(
                x,
                y,
                star.size * twinkle,
                paint
            )

            if (star.size > 1.8f) {
                paint.alpha = alpha / 3

                canvas.drawLine(
                    x,
                    y,
                    x - star.drift * width * 0.08f,
                    y - star.speed * height * 0.08f,
                    paint
                )
            }
        }

        canvas.restoreToCount(save)
        scheduleSelf(frame, now + 16L)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(
        colorFilter: android.graphics.ColorFilter?
    ) {
        paint.colorFilter = colorFilter
    }

    override fun getOpacity(): Int {
        return PixelFormat.OPAQUE
    }

    override fun setVisible(
        visible: Boolean,
        restart: Boolean
    ): Boolean {
        if (visible) {
            lastFrame = 0L
            invalidateSelf()
        } else {
            unscheduleSelf(frame)
        }

        return super.setVisible(visible, restart)
    }
}
