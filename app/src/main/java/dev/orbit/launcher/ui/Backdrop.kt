package dev.orbit.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import dev.orbit.launcher.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.util.Random
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Фон: планета в цвете приложения. Рисуется один раз в картинку на фоновом потоке,
 * дальше GPU просто кладёт одну непрозрачную текстуру (две — на время перехода).
 */
@Composable
fun Backdrop(vm: MainViewModel, dimmed: Boolean) {
    var current by remember { mutableStateOf<ImageBitmap?>(null) }
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        combine(vm.focusAccent, vm.theme) { focus, theme -> hueOf(theme.accent ?: focus) }
            .distinctUntilChanged()
            .conflate()
            .collect { hue ->
                val old = current
                val next = withContext(Dispatchers.Default) { BackdropArt.get(hue) }
                if (old == null || !vm.effects.value) {
                    current = next
                    return@collect
                }
                if (next !== old) {
                    previous = old
                    fade.snapTo(0f)
                    current = next
                    fade.animateTo(1f, tween(420))
                    previous = null
                }
                // Пока листают быстро, фон не дёргаем
                delay(120)
            }
    }

    androidx.compose.foundation.layout.Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val dst = IntSize(size.width.roundToInt(), size.height.roundToInt())
                val now = current
                if (now == null) {
                    drawRect(OrbitColors.Bg2)
                } else {
                    previous?.let { drawImage(it, dstSize = dst) }
                    drawImage(now, dstSize = dst, alpha = if (previous == null) 1f else fade.value)
                }
                if (dimmed) drawRect(Color(0x8C04060C))
            },
    )
}

private fun hueOf(color: Int): Int {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color, hsv)
    return (hsv[0] / 10f).roundToInt() * 10 % 360
}

private object BackdropArt {
    private const val W = 960
    private const val H = 540
    private val cache = LruCache<Int, ImageBitmap>(4)

    @Synchronized
    fun get(hue: Int): ImageBitmap = cache.get(hue) ?: render(hue.toFloat()).also { cache.put(hue, it) }

    private fun hsv(h: Float, s: Float, v: Float, a: Float = 1f) =
        android.graphics.Color.HSVToColor((a * 255).roundToInt(), floatArrayOf(h, s, v))

    private fun render(h: Float): ImageBitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val clamp = Shader.TileMode.CLAMP

        p.shader = LinearGradient(0f, 0f, 0f, H.toFloat(), hsv(h, .62f, .13f), hsv(h, .55f, .035f), clamp)
        c.drawPaint(p)

        p.shader = null
        val rnd = Random(7)
        repeat(90) {
            val a = .1f + .5f * rnd.nextFloat() * rnd.nextFloat()
            p.color = android.graphics.Color.argb((a * 255).toInt(), 255, 255, 255)
            c.drawCircle(rnd.nextFloat() * W, rnd.nextFloat() * H * .55f, .5f + .7f * rnd.nextFloat(), p)
        }

        val cx = .74f * W
        val cy = 1.02f * H
        val r = .84f * H

        // атмосфера: снаружи кромки
        val outer = r * 1.32f
        val edge = .97f / 1.32f
        p.color = -1
        p.shader = RadialGradient(
            cx, cy, outer,
            intArrayOf(hsv(h, .65f, .95f, .55f), hsv(h, .65f, .95f, .55f), hsv(h, .65f, .95f, .30f), hsv(h, .65f, .95f, .10f), hsv(h, .65f, .95f, 0f)),
            floatArrayOf(0f, edge, edge + (1 - edge) * .12f, edge + (1 - edge) * .4f, 1f),
            clamp,
        )
        c.drawCircle(cx, cy, outer, p)

        // тело планеты
        p.shader = RadialGradient(
            cx + .25f * r, cy - 1.02f * r, r * 1.25f,
            intArrayOf(hsv(h, .55f, .62f), hsv(h, .68f, .36f), hsv(h, .7f, .13f), hsv(h, .6f, .04f)),
            floatArrayOf(0f, .18f, .5f, 1f),
            clamp,
        )
        c.drawCircle(cx, cy, r, p)

        // светлая кромка
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.6f
        p.shader = RadialGradient(
            cx + .25f * r, cy - r, r * .95f,
            intArrayOf(hsv(h, .18f, 1f, .95f), hsv(h, .4f, 1f, .5f), hsv(h, .5f, 1f, 0f)),
            floatArrayOf(0f, .4f, 1f),
            clamp,
        )
        c.drawCircle(cx, cy, r, p)

        // орбита и спутник
        p.shader = null
        p.strokeWidth = 1f
        p.color = hsv(h, .3f, 1f, .16f)
        c.drawCircle(cx, cy, r * 1.1f, p)
        p.style = Paint.Style.FILL
        p.color = hsv(h, .12f, 1f, .95f)
        val a = Math.toRadians(-112.0)
        c.drawCircle(cx + r * 1.1f * cos(a).toFloat(), cy + r * 1.1f * sin(a).toFloat(), 4.5f, p)

        val gpu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { bmp.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
        } else {
            null
        }
        return (gpu ?: bmp).asImageBitmap()
    }
}
