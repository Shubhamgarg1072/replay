package com.replay.core.designsystem.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The canvas draws its iconography from primitive shapes rather than an icon font, and so does
 * this: a dozen hand-drawn glyphs, no icon dependency, identical weight in both themes.
 */
object Glyph {

    @Composable
    fun Play(color: Color, size: Dp = 10.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            drawPath(
                Path().apply {
                    moveTo(0f, 0f)
                    lineTo(this@Canvas.size.width, this@Canvas.size.height / 2f)
                    lineTo(0f, this@Canvas.size.height)
                    close()
                },
                color,
            )
        }

    @Composable
    fun Record(color: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) =
        Box(modifier.size(size).background(color, CircleShape))

    @Composable
    fun Pause(color: Color, height: Dp = 11.dp, modifier: Modifier = Modifier) =
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            repeat(2) { Box(Modifier.size(3.dp, height).background(color)) }
        }

    @Composable
    fun Stop(color: Color, size: Dp = 10.dp, modifier: Modifier = Modifier) =
        Box(modifier.size(size).background(color, androidx.compose.foundation.shape.RoundedCornerShape(2.dp)))

    @Composable
    fun Check(color: Color, size: Dp = 12.dp, strokeWidth: Dp = 2.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawPath(
                Path().apply {
                    moveTo(w * 0.16f, h * 0.54f)
                    lineTo(w * 0.42f, h * 0.80f)
                    lineTo(w * 0.86f, h * 0.22f)
                },
                color,
                style = Stroke(width = strokeWidth.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }

    @Composable
    fun Cross(color: Color, size: Dp = 11.dp, strokeWidth: Dp = 1.8.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val cap = androidx.compose.ui.graphics.StrokeCap.Round
            drawLine(color, Offset(w * 0.18f, h * 0.18f), Offset(w * 0.82f, h * 0.82f), strokeWidth.toPx(), cap)
            drawLine(color, Offset(w * 0.82f, h * 0.18f), Offset(w * 0.18f, h * 0.82f), strokeWidth.toPx(), cap)
        }

    @Composable
    fun Plus(color: Color, size: Dp = 13.dp, strokeWidth: Dp = 1.6.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val c = this.size.width / 2f
            drawLine(color, Offset(c, 0f), Offset(c, this.size.height), strokeWidth.toPx())
            drawLine(color, Offset(0f, c), Offset(this.size.width, c), strokeWidth.toPx())
        }

    @Composable
    fun Minus(color: Color, size: Dp = 13.dp, strokeWidth: Dp = 1.6.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val c = this.size.height / 2f
            drawLine(color, Offset(0f, c), Offset(this.size.width, c), strokeWidth.toPx())
        }

    /** ← back. */
    @Composable
    fun ArrowBack(color: Color, size: Dp = 18.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(width = 1.7.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, Offset(w * 0.12f, h / 2), Offset(w * 0.9f, h / 2), stroke.width, stroke.cap)
            drawPath(
                Path().apply {
                    moveTo(w * 0.44f, h * 0.22f)
                    lineTo(w * 0.12f, h * 0.5f)
                    lineTo(w * 0.44f, h * 0.78f)
                },
                color,
                style = stroke,
            )
        }

    /** ↑ used by Export. */
    @Composable
    fun ArrowUp(color: Color, size: Dp = 13.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(width = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(color, Offset(w / 2, h * 0.9f), Offset(w / 2, h * 0.12f), stroke.width, stroke.cap)
            drawPath(
                Path().apply {
                    moveTo(w * 0.2f, h * 0.42f)
                    lineTo(w * 0.5f, h * 0.12f)
                    lineTo(w * 0.8f, h * 0.42f)
                },
                color,
                style = stroke,
            )
        }

    enum class ChevronDirection { Up, Down, Right }

    @Composable
    fun Chevron(color: Color, direction: ChevronDirection, size: Dp = 12.dp, modifier: Modifier = Modifier) {
        val degrees = when (direction) {
            ChevronDirection.Down -> 0f
            ChevronDirection.Up -> 180f
            ChevronDirection.Right -> 270f
        }
        Canvas(modifier.size(size).rotate(degrees)) {
            drawPath(
                Path().apply {
                    moveTo(this@Canvas.size.width * 0.18f, this@Canvas.size.height * 0.36f)
                    lineTo(this@Canvas.size.width * 0.5f, this@Canvas.size.height * 0.68f)
                    lineTo(this@Canvas.size.width * 0.82f, this@Canvas.size.height * 0.36f)
                },
                color,
                style = Stroke(width = 1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
        }
    }

    /** ⋮ overflow. */
    @Composable
    fun Overflow(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) =
        Column(
            modifier.size(size),
            verticalArrangement = Arrangement.spacedBy(2.5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            repeat(3) { Box(Modifier.size(2.6.dp).background(color, CircleShape)) }
        }

    /** ≡ drag handle. */
    @Composable
    fun DragHandle(color: Color, modifier: Modifier = Modifier) =
        Column(modifier, verticalArrangement = Arrangement.spacedBy(2.5.dp)) {
            repeat(3) { Box(Modifier.size(11.dp, 1.5.dp).background(color)) }
        }

    /** ⇅ sort. */
    @Composable
    fun Sort(color: Color, size: Dp = 16.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = 1.5.dp.toPx()
            drawLine(color, Offset(w * 0.3f, h * 0.1f), Offset(w * 0.3f, h * 0.9f), stroke)
            drawLine(color, Offset(w * 0.7f, h * 0.1f), Offset(w * 0.7f, h * 0.9f), stroke)
            drawArrowHead(color, Offset(w * 0.3f, h * 0.1f), up = true, w = w, stroke = stroke)
            drawArrowHead(color, Offset(w * 0.7f, h * 0.9f), up = false, w = w, stroke = stroke)
        }

    private fun DrawScope.drawArrowHead(color: Color, tip: Offset, up: Boolean, w: Float, stroke: Float) {
        val dy = if (up) w * 0.2f else -w * 0.2f
        drawLine(color, tip, Offset(tip.x - w * 0.14f, tip.y + dy), stroke)
        drawLine(color, tip, Offset(tip.x + w * 0.14f, tip.y + dy), stroke)
    }

    @Composable
    fun Search(color: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val r = this.size.minDimension * 0.33f
            drawCircle(color, radius = r, center = Offset(r + 1f, r + 1f), style = Stroke(1.5.dp.toPx()))
            drawLine(
                color,
                Offset(r * 1.75f + 1f, r * 1.75f + 1f),
                Offset(this.size.width - 1f, this.size.height - 1f),
                1.5.dp.toPx(),
                androidx.compose.ui.graphics.StrokeCap.Round,
            )
        }

    /** ◎ tap target. */
    @Composable
    fun Tap(color: Color, size: Dp = 13.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            drawCircle(color, radius = this.size.minDimension / 2f - 0.7.dp.toPx(), style = Stroke(1.4.dp.toPx()))
            drawCircle(color, radius = this.size.minDimension * 0.17f)
        }

    /** ↕ scroll / swipe. */
    @Composable
    fun Scroll(color: Color, size: Dp = 13.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = 1.5.dp.toPx()
            drawLine(color, Offset(w / 2, h * 0.08f), Offset(w / 2, h * 0.92f), stroke)
            drawArrowHead(color, Offset(w / 2, h * 0.08f), up = true, w = w, stroke = stroke)
            drawArrowHead(color, Offset(w / 2, h * 0.92f), up = false, w = w, stroke = stroke)
        }

    /** ⌨ keyboard. */
    @Composable
    fun Keyboard(color: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color,
                topLeft = Offset(0f, h * 0.2f),
                size = Size(w, h * 0.6f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx()),
                style = Stroke(1.2.dp.toPx()),
            )
            val dot = 1.1.dp.toPx()
            listOf(0.22f, 0.5f, 0.78f).forEach { x ->
                drawCircle(color, dot, Offset(w * x, h * 0.38f))
            }
            drawLine(color, Offset(w * 0.3f, h * 0.62f), Offset(w * 0.7f, h * 0.62f), 1.2.dp.toPx())
        }

    /** ↻ retry / heal. */
    @Composable
    fun Refresh(color: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val inset = 1.4.dp.toPx()
            drawArc(
                color,
                startAngle = 40f,
                sweepAngle = 285f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(this.size.width - inset * 2, this.size.height - inset * 2),
                style = Stroke(1.6.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            val w = this.size.width
            drawPath(
                Path().apply {
                    moveTo(w * 0.66f, 0f)
                    lineTo(w * 1.0f, w * 0.2f)
                    lineTo(w * 0.62f, w * 0.36f)
                    close()
                },
                color,
            )
        }

    @Composable
    fun Trash(color: Color, size: Dp = 14.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = 1.3.dp.toPx()
            drawLine(color, Offset(w * 0.1f, h * 0.24f), Offset(w * 0.9f, h * 0.24f), stroke)
            drawLine(color, Offset(w * 0.38f, h * 0.12f), Offset(w * 0.62f, h * 0.12f), stroke)
            drawPath(
                Path().apply {
                    moveTo(w * 0.2f, h * 0.3f)
                    lineTo(w * 0.28f, h * 0.92f)
                    lineTo(w * 0.72f, h * 0.92f)
                    lineTo(w * 0.8f, h * 0.3f)
                },
                color,
                style = Stroke(stroke),
            )
        }

    @Composable
    fun Clock(color: Color, size: Dp = 12.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val r = this.size.minDimension / 2f - 0.7.dp.toPx()
            drawCircle(color, r, style = Stroke(1.3.dp.toPx()))
            val c = Offset(this.size.width / 2, this.size.height / 2)
            drawLine(color, c, c.copy(y = c.y - r * 0.55f), 1.3.dp.toPx())
            drawLine(color, c, c.copy(x = c.x + r * 0.45f), 1.3.dp.toPx())
        }

    /** Padlock: a step whose value lives in the credential vault, never in the database. */
    @Composable
    fun Lock(color: Color, size: Dp = 13.dp, modifier: Modifier = Modifier) =
        Canvas(modifier.size(size)) {
            val w = this.size.width
            val h = this.size.height
            drawRoundRect(
                color,
                topLeft = Offset(w * 0.16f, h * 0.45f),
                size = Size(w * 0.68f, h * 0.45f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx()),
            )
            drawArc(
                color,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.3f, h * 0.16f),
                size = Size(w * 0.4f, h * 0.42f),
                style = Stroke(1.5.dp.toPx()),
            )
        }

    /** Small phone outline used in the device badge. */
    @Composable
    fun Device(color: Color, height: Dp = 10.dp, modifier: Modifier = Modifier) =
        Box(
            modifier
                .size(height * 0.7f, height)
                .border(1.dp, color, androidx.compose.foundation.shape.RoundedCornerShape(1.5.dp)),
        )

    /** Indeterminate spinner used by the running step and the replaying bubble. */
    @Composable
    fun Spinner(color: Color, trackColor: Color, size: Dp = 22.dp, strokeWidth: Dp = 2.dp, modifier: Modifier = Modifier) {
        val transition = rememberInfiniteTransition(label = "spinner")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "spinner-angle",
        )
        Canvas(modifier.size(size)) {
            val inset = strokeWidth.toPx() / 2
            val arcSize = Size(this.size.width - strokeWidth.toPx(), this.size.height - strokeWidth.toPx())
            drawArc(trackColor, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth.toPx()))
            drawArc(color, angle, 90f, false, Offset(inset, inset), arcSize, style = Stroke(strokeWidth.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round))
        }
    }
}
