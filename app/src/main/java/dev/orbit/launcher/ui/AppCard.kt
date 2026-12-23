package dev.orbit.launcher.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.orbit.launcher.data.AppInfo
import dev.orbit.launcher.data.AppVisual
import dev.orbit.launcher.data.IconCache
import kotlin.math.roundToInt

/**
 * Лёгкая карточка: одна текстура, рамка и свечение. Анимация фокуса живёт
 * в слое отрисовки и не вызывает перекомпоновку.
 */
@Composable
fun AppCard(
    app: AppInfo,
    icons: IconCache,
    effects: Boolean,
    modifier: Modifier = Modifier,
    /** Режим перестановки */
    highlighted: Boolean = false,
    onPreviewKey: ((KeyEvent) -> Boolean)? = null,
    onFocused: () -> Unit,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val visual by produceState<AppVisual?>(icons.peek(app), app) { value = icons.get(app) }
    var focused by remember { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    val previewKey by rememberUpdatedState(onPreviewKey)

    val focus = animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = if (effects) tween(130) else snap(),
        label = "focus",
    )
    val glowTint = remember(visual) { visual?.let { ColorFilter.tint(Color(it.accent)) } }

    // Сообщаем о фокусе и когда карточка допеклась уже под фокусом
    LaunchedEffect(focused, visual) { if (focused) onFocused() }

    val keys = remember { CardKeys() }

    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                val s = 1f + 0.09f * focus.value
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                val f = focus.value
                val radius = size.width * IconCache.RADIUS / IconCache.W
                val v = visual
                if (f > 0.01f && glowTint != null) {
                    val k = size.width / Glow.CARD_W
                    drawImage(
                        Glow.image,
                        dstOffset = IntOffset((-Glow.PAD * k).roundToInt(), (-Glow.PAD * k).roundToInt()),
                        dstSize = IntSize(
                            ((Glow.CARD_W + 2 * Glow.PAD) * k).roundToInt(),
                            ((Glow.CARD_H + 2 * Glow.PAD) * k).roundToInt(),
                        ),
                        alpha = f * 0.85f,
                        colorFilter = glowTint,
                    )
                }
                if (v == null) {
                    drawRoundRect(OrbitColors.Chip, cornerRadius = CornerRadius(radius))
                } else {
                    drawImage(v.card, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
                if (f > 0.01f || highlighted) {
                    val w = 2.5.dp.toPx()
                    drawRoundRect(
                        color = if (highlighted) OrbitColors.Accent else OrbitColors.Focus,
                        topLeft = Offset(-w / 2, -w / 2),
                        size = Size(size.width + w, size.height + w),
                        cornerRadius = CornerRadius(radius + w / 2),
                        style = Stroke(w),
                        alpha = if (highlighted) 1f else f,
                    )
                }
            }
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused) keys.reset()
            }
            .onKeyEvent { ev -> previewKey?.invoke(ev) == true || keys.handle(ev, { click() }, { longClick() }) }
            // Одна подпись на карточку: меньше работы службе спец. возможностей
            .clearAndSetSemantics {
                contentDescription = app.label
                onClick { click(); true }
                onLongClick { longClick(); true }
            }
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onLongPress = { longClick() }, onTap = { click() }) },
    )
}

/** OK на пульте: коротко — по отпусканию, долго — по первому автоповтору */
private class CardKeys {
    private var pressed = false
    private var longFired = false

    fun reset() {
        pressed = false
        longFired = false
    }

    fun handle(ev: KeyEvent, onClick: () -> Unit, onLongClick: () -> Unit): Boolean {
        val ok = ev.key == Key.DirectionCenter || ev.key == Key.Enter ||
            ev.key == Key.NumPadEnter || ev.key == Key.ButtonA
        if (!ok) return false
        when (ev.type) {
            KeyEventType.KeyDown -> {
                if (ev.nativeKeyEvent.repeatCount == 0) {
                    pressed = true
                    longFired = false
                } else if (pressed && !longFired) {
                    longFired = true
                    onLongClick()
                }
            }
            KeyEventType.KeyUp -> {
                val click = pressed && !longFired
                reset()
                if (click) onClick()
            }
        }
        return true
    }
}

/** Мягкое свечение: размываем один раз, дальше только красим */
private object Glow {
    const val CARD_W = 208
    const val CARD_H = 117
    const val PAD = 34

    val image by lazy {
        val bmp = Bitmap.createBitmap(CARD_W + 2 * PAD, CARD_H + 2 * PAD, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            maskFilter = BlurMaskFilter(PAD * 0.62f, BlurMaskFilter.Blur.NORMAL)
        }
        val o = PAD.toFloat()
        Canvas(bmp).drawRoundRect(o, o, o + CARD_W, o + CARD_H, 12f, 12f, p)
        bmp.asImageBitmap()
    }
}
