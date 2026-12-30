package app.fingram.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.fingram.core.Money
import app.fingram.core.niceCeiling
import kotlin.math.ceil

data class Bar(val label: String, val amount: Long, /** Drawn as an outline. */ val unfinished: Boolean)

/** Amounts over time. Tapping anywhere above a label selects that bar. */
@Composable
fun BarChart(
    bars: List<Bar>, selected: Int, color: Color, description: String, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val ink = MaterialTheme.colorScheme.onSurface
    val mutedInk = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val style = numberStyle
    val currentOnSelect by rememberUpdatedState(onSelect)

    val top = niceCeiling(bars.maxOf { it.amount })
    // Refunds of older purchases can take a period below zero.
    val lowest = bars.minOf { it.amount }
    val bottom = if (lowest < 0) -niceCeiling(-lowest) else 0L

    val scale = listOfNotNull(top, top / 2, 0L, bottom.takeIf { it < 0 })
        .map { it to measurer.measure(Money.compact(it, style), labelStyle, maxLines = 1) }
    // Room for the scale on the left.
    val gutter = with(LocalDensity.current) { maxOf(36.dp.toPx(), scale.maxOf { it.second.size.width } + 6.dp.toPx()) }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics { contentDescription = description }
            .pointerInput(bars.size, gutter) {
                detectTapGestures { tap ->
                    val slot = (size.width - gutter) / bars.size
                    currentOnSelect(((tap.x - gutter) / slot).toInt().coerceIn(bars.indices))
                }
            },
    ) {
        val labels = bars.map { measurer.measure(it.label, labelStyle, maxLines = 1) }
        val labelHeight = labels.maxOf { it.size.height }.toFloat()
        val gap = 6.dp.toPx()
        val plotTop = labelHeight + 2.dp.toPx()
        val plotBottom = size.height - labelHeight - gap
        fun y(amount: Long) = plotTop + (plotBottom - plotTop) * (top - amount).toFloat() / (top - bottom)

        val start = gutter
        scale.forEach { (tick, text) ->
            val lineY = y(tick)
            drawText(text, mutedInk, Offset(0f, lineY - text.size.height / 2))
            drawLine(gridColor, Offset(start, lineY), Offset(size.width, lineY), 1.dp.toPx())
        }

        val slot = (size.width - start) / bars.size
        val width = minOf(slot * 0.62f, 24.dp.toPx())
        bars.forEachIndexed { index, bar ->
            if (bar.amount == 0L) return@forEachIndexed
            val left = start + slot * index + (slot - width) / 2
            drawBar(
                Rect(left, minOf(y(bar.amount), y(0)), left + width, maxOf(y(bar.amount), y(0))),
                up = bar.amount > 0,
                color = if (index == selected) color else color.copy(alpha = 0.5f),
                outline = bar.unfinished,
            )
        }

        // Skips labels when they would touch, for example with a large system font. Counted from
        // the end, because the latest period matters most.
        val widest = labels.maxOf { it.size.width } + 2.dp.toPx()
        val step = ceil(widest / slot).toInt().coerceAtLeast(1)
        labels.forEachIndexed { index, text ->
            if ((bars.lastIndex - index) % step != 0) return@forEachIndexed
            val x = (start + slot * index + (slot - text.size.width) / 2).coerceIn(0f, size.width - text.size.width)
            drawText(text, if (index == selected) ink else mutedInk, Offset(x, size.height - labelHeight))
        }
        if (selected in bars.indices) {
            val left = start + slot * selected
            val inset = 3.dp.toPx()
            drawLine(ink, Offset(left + inset, size.height), Offset(left + slot - inset, size.height), 2.dp.toPx())
        }
    }
}

/** Rounded at the end that shows the amount, and square on the zero line. */
private fun DrawScope.drawBar(rect: Rect, up: Boolean, color: Color, outline: Boolean) {
    val stroke = 2.dp.toPx()
    val area = if (outline) rect.deflate(stroke / 2) else rect
    val radius = CornerRadius(4.dp.toPx())
    // Too low for an outline to be recognisable.
    if (outline && area.height > stroke * 2) {
        drawPath(barPath(area, up, radius), color.copy(alpha = color.alpha * 0.25f))
        drawPath(barPath(area, up, radius), color, style = Stroke(stroke))
    } else {
        drawPath(barPath(Rect(rect.topLeft, Size(rect.width, maxOf(rect.height, 1f))), up, radius), color)
    }
}

private fun barPath(area: Rect, up: Boolean, radius: CornerRadius) = Path().apply {
    val round = if (area.height < radius.y) CornerRadius(area.height) else radius
    val none = CornerRadius.Zero
    addRoundRect(
        if (up) RoundRect(area, round, round, none, none) else RoundRect(area, none, none, round, round),
    )
}
