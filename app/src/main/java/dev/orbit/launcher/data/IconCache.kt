package dev.orbit.launcher.data

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Готовая карточка целиком: фон, иконка/баннер, подпись и скругления уже в текстуре. */
class AppVisual(
    val card: ImageBitmap,
    /** Яркий цвет приложения: подсветка фокуса и фон экрана */
    val accent: Int,
)

/**
 * Карточка печётся один раз и лежит на диске. На экране это одна текстура
 * вместо стопки «фон + клип + картинка + текст», поэтому скролл не нагружает GPU приставки.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IconCache(private val context: Context) {

    // Не больше двух потоков: иначе декодирование отбирает ядра у интерфейса
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))
    private val memory = ConcurrentHashMap<String, Pair<String, AppVisual>>()
    private val jobs = ConcurrentHashMap<String, Deferred<AppVisual>>()
    private val dir = File(context.cacheDir, "cards").apply { mkdirs() }

    private fun keyOf(app: AppInfo) =
        "${app.pkg}~${app.updated.toString(36)}${Integer.toHexString(app.label.hashCode())}v$VERSION"

    fun peek(app: AppInfo): AppVisual? = memory[app.pkg]?.takeIf { it.first == keyOf(app) }?.second

    suspend fun get(app: AppInfo): AppVisual = peek(app) ?: request(app).await()

    /** Прогреть всё заранее, чтобы при скролле карточки были уже готовы */
    fun preload(apps: List<AppInfo>) {
        apps.forEach { if (peek(it) == null) request(it) }
    }

    fun invalidate(pkg: String) {
        memory.remove(pkg)
    }

    private fun request(app: AppInfo): Deferred<AppVisual> {
        val key = keyOf(app)
        return jobs.getOrPut(key) {
            scope.async {
                try {
                    val visual = fromDisk(key) ?: bake(app, key)
                    memory[app.pkg] = key to visual
                    visual
                } finally {
                    jobs.remove(key)
                }
            }
        }
    }

    // ---------- диск ----------

    private fun fromDisk(key: String): AppVisual? = runCatching {
        val file = dir.listFiles { _, name -> name.startsWith("$key~") }?.firstOrNull() ?: return null
        val accent = file.name.substringAfterLast('~').substringBefore('.').toLong(16).toInt()
        val opts = BitmapFactory.Options().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) inPreferredConfig = Bitmap.Config.HARDWARE
        }
        BitmapFactory.decodeFile(file.path, opts)?.let { AppVisual(it.asImageBitmap(), accent) }
    }.getOrNull()

    private fun toDisk(app: AppInfo, key: String, bmp: Bitmap, accent: Int) {
        runCatching {
            dir.listFiles { _, name -> name.startsWith("${app.pkg}~") }?.forEach { it.delete() }
            val tmp = File(dir, "tmp-$key")
            @Suppress("DEPRECATION")
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.WEBP, 92, it) }
            tmp.renameTo(File(dir, "$key~${Integer.toHexString(accent)}.webp"))
        }
    }

    // ---------- рендер ----------

    private fun bake(app: AppInfo, key: String): AppVisual {
        val pm = context.packageManager
        val cn = ComponentName(app.pkg, app.activity)
        val banner: Drawable? = runCatching { pm.getActivityBanner(cn) }.getOrNull()
            ?: runCatching { pm.getApplicationBanner(app.pkg) }.getOrNull()

        val flat = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(flat)
        val accent: Int
        if (banner != null) {
            c.drawColor(Color.rgb(18, 22, 34))
            draw(banner, c, 0, 0, W, H)
            accent = accentOf(flat)
        } else {
            val icon = runCatching { pm.getActivityIcon(cn) }.getOrNull() ?: pm.defaultActivityIcon
            val small = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888)
            draw(icon, Canvas(small), 0, 0, ICON, ICON)
            accent = accentOf(small)
            val hsv = FloatArray(3).also { Color.colorToHSV(accent, it) }
            val bg = Paint(Paint.DITHER_FLAG)
            bg.shader = LinearGradient(
                0f, 0f, W.toFloat(), H.toFloat(),
                Color.HSVToColor(floatArrayOf(hsv[0], hsv[1] * 0.8f, 0.42f)),
                Color.HSVToColor(floatArrayOf(hsv[0], hsv[1] * 0.9f, 0.16f)),
                Shader.TileMode.CLAMP,
            )
            c.drawPaint(bg)
            c.drawBitmap(small, (W - ICON) / 2f, 34f, Paint(Paint.FILTER_BITMAP_FLAG))
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 34f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            val label = TextUtils.ellipsize(app.label, tp, W - 48f, TextUtils.TruncateAt.END).toString()
            c.drawText(label, W / 2f, 200f, tp)
        }

        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = BitmapShader(flat, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        Canvas(out).drawRoundRect(0f, 0f, W.toFloat(), H.toFloat(), RADIUS, RADIUS, p)
        toDisk(app, key, out, accent)

        // HARDWARE: текстура уже в видеопамяти, загрузка не попадает в кадр анимации
        val gpu = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { out.copy(Bitmap.Config.HARDWARE, false) }.getOrNull()
        } else {
            null
        }
        return AppVisual((gpu ?: out).asImageBitmap(), accent)
    }

    private fun draw(d: Drawable, c: Canvas, l: Int, t: Int, r: Int, b: Int) {
        runCatching {
            d.setBounds(l, t, r, b)
            d.draw(c)
        }
    }

    /** Самый заметный насыщенный оттенок картинки, приведённый к яркому и не кислотному виду */
    private fun accentOf(src: Bitmap): Int {
        val n = 24
        val px = IntArray(n * n)
        Bitmap.createScaledBitmap(src, n, n, true).getPixels(px, 0, n, 0, 0, n, n)
        val weight = FloatArray(12)
        val hueSum = FloatArray(12)
        val hsv = FloatArray(3)
        for (p in px) {
            if (Color.alpha(p) < 128) continue
            Color.colorToHSV(p, hsv)
            if (hsv[1] < 0.2f || hsv[2] < 0.15f) continue
            val w = hsv[1] * hsv[2]
            val bin = (hsv[0] / 30f).toInt().coerceIn(0, 11)
            weight[bin] += w
            hueSum[bin] += w * hsv[0]
        }
        val best = weight.indices.maxByOrNull { weight[it] } ?: return DEFAULT_ACCENT
        if (weight[best] < 6f) return DEFAULT_ACCENT
        return Color.HSVToColor(floatArrayOf(hueSum[best] / weight[best], 0.62f, 0.95f))
    }

    companion object {
        const val W = 416
        const val H = 234
        const val RADIUS = 22f
        val DEFAULT_ACCENT: Int = 0xFF6C8CFF.toInt()
        private const val ICON = 112
        private const val VERSION = 1
    }
}
