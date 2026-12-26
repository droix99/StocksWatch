package com.stockswatch.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.roundToInt

/** A line that is [gain] above the starting price and [loss] below it, with a soft area in between. */
private fun DrawScope.splitLine(points: List<Offset>, baseY: Float, gain: Color, loss: Color, stroke: Float) {
    val line = Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) } }
    val area = Path().apply { addPath(line); lineTo(points.last().x, baseY); lineTo(points.first().x, baseY); close() }
    val style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
    clipRect(top = -stroke, bottom = baseY) { drawPath(area, gain.copy(alpha = 0.18f)); drawPath(line, gain, style = style) }
    clipRect(top = baseY, bottom = size.height + stroke) { drawPath(area, loss.copy(alpha = 0.18f)); drawPath(line, loss, style = style) }
}

private fun DrawScope.dashes(y: Float, width: Float, color: Color) =
    drawLine(color, Offset(0f, y), Offset(width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))

@Composable
fun Spark(a: Asset, modifier: Modifier) {
    val gain = trendColor(1.0)
    val loss = trendColor(-1.0)
    val rule = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    Canvas(modifier) {
        if (a.spark.size < 2) return@Canvas
        val low = minOf(a.spark.min(), a.before)
        val span = (maxOf(a.spark.max(), a.before) - low).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = size.height * (1 - ((v - low) / span).toFloat())
        dashes(y(a.before), size.width, rule)
        splitLine(a.spark.mapIndexed { i, v -> Offset(i * size.width / (a.spark.size - 1), y(v)) }, y(a.before), gain, loss, 1.75.dp.toPx())
    }
}

/** The price chart with round axis values, the starting price [base], alert targets and a crosshair for [selected]. */
@Composable
fun PriceChart(
    data: List<Candle>, asCandles: Boolean, base: Double, targets: List<Double>, revealKey: Any,
    time: (Long) -> String, selected: Int?, onSelect: (Int?) -> Unit, modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val gain = trendColor(1.0)
    val loss = trendColor(-1.0)
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", color = colors.onSurfaceVariant)
    val price = data.last().close
    val low = minOf(if (asCandles) data.minOf { it.low } else data.minOf { it.close }, base)
    val high = maxOf(if (asCandles) data.maxOf { it.high } else data.maxOf { it.close }, base).let { if (it > low) it else low + abs(low) * 0.01 + 1e-9 }
    val step = tickStep(low, high)
    val digits = maxOf(0, -floor(log10(step) + 1e-9).toInt())
    val number = NumberFormat.getNumberInstance(currentLocale())
    fun label(v: Double, d: Int) = number.apply { minimumFractionDigits = d; maximumFractionDigits = d }.format(v)
    val ticks = generateSequence(ceil(low / step)) { it + 1 }.map { it * step }.takeWhile { it <= high }.toList()
    val tickLabels = ticks.map { measurer.measure(label(it, digits), small) }
    val tag = measurer.measure(label(price, maxOf(digits, if (price >= 1000) 0 else maxOf(2, 2 - floor(log10(price)).toInt()))), small.copy(color = colors.surface, fontWeight = FontWeight.Bold))
    val gap = with(LocalDensity.current) { 6.dp.toPx() }
    val axis = maxOf(tickLabels.maxOfOrNull { it.size.width } ?: 0, tag.size.width) + 2 * gap

    val reveal = remember(revealKey) { Animatable(0f) }
    LaunchedEffect(revealKey) { reveal.animateTo(1f, tween(500)) }
    val current by rememberUpdatedState(selected)
    val select by rememberUpdatedState(onSelect)
    val count = data.size
    fun PointerInputScope.at(x: Float) = (x / (size.width - axis)).let { if (asCandles) floor(it * count).toInt() else (it * (count - 1)).roundToInt() }.coerceIn(0, count - 1)
    val touch = Modifier.pointerInput(count, asCandles, axis) {
        detectTapGestures { select(if (current == null) at(it.x) else null) }
    }.pointerInput(count, asCandles, axis) {
        detectHorizontalDragGestures({ select(at(it.x)) }, { select(null) }, { select(null) }) { change, _ ->
            change.consume()
            select(at(change.position.x))
        }
    }

    Canvas(modifier.then(touch)) {
        val pad = 8.dp.toPx()
        val bottom = size.height - tag.size.height - pad
        val width = size.width - axis
        val pitch = width / data.size
        fun x(i: Int) = if (asCandles) (i + 0.5f) * pitch else i * width / (data.size - 1)
        fun y(v: Double) = pad + (bottom - 2 * pad) * (1 - ((v - low) / (high - low)).toFloat())
        val priceY = y(price)

        ticks.forEachIndexed { i, v ->
            drawLine(colors.outlineVariant, Offset(0f, y(v)), Offset(width, y(v)), 1.dp.toPx())
            val text = tickLabels[i]
            if (abs(y(v) - priceY) > text.size.height * 1.2f) drawText(text, topLeft = Offset(width + gap, y(v) - text.size.height / 2))
        }
        val shown = minOf(4, data.size)
        val hours = data.indices.filter { data[it].time % 3600 == 0L }
        for (n in 0 until shown) {
            val near = ((n + 0.5f) * data.size / shown).toInt()
            val i = hours.minByOrNull { abs(it - near) } ?: near
            val text = measurer.measure(time(data[i].time), small)
            drawText(text, topLeft = Offset((x(i) - text.size.width / 2).coerceIn(0f, width - text.size.width), size.height - text.size.height))
        }

        if (selected != null) drawLine(colors.onSurfaceVariant, Offset(x(selected), 0f), Offset(x(selected), bottom), 1.dp.toPx())
        clipRect(top = 0f, bottom = bottom, right = width * reveal.value) {
            dashes(y(base), width, colors.onSurfaceVariant)
            targets.filter { it in low..high }.forEach { drawLine(colors.secondary, Offset(0f, y(it)), Offset(width, y(it)), 1.5.dp.toPx()) }
            if (asCandles) {
                val body = (pitch * 0.68f).coerceAtMost(12.dp.toPx())
                data.forEachIndexed { i, c ->
                    val color = (if (c.close >= c.open) gain else loss).let { if (selected == null || selected == i) it else it.copy(alpha = 0.45f) }
                    drawLine(color, Offset(x(i), y(c.high)), Offset(x(i), y(c.low)), 1.25.dp.toPx())
                    val top = y(maxOf(c.open, c.close))
                    val height = maxOf(y(minOf(c.open, c.close)) - top, 1.5.dp.toPx())
                    drawRoundRect(color, Offset(x(i) - body / 2, top), Size(body, height), CornerRadius(1.dp.toPx()))
                }
            } else splitLine(data.mapIndexed { i, c -> Offset(x(i), y(c.close)) }, y(base), gain, loss, 2.dp.toPx())
        }

        if (selected != null) {
            if (!asCandles) dot(Offset(x(selected), y(data[selected].close)), colors.onSurface, colors.surface)
        } else if (!asCandles && reveal.value == 1f) dot(Offset(width, priceY), if (price < base) loss else gain, colors.surface)

        val box = Size(axis - gap / 2, tag.size.height + 4.dp.toPx())
        drawRoundRect(if (price < base) loss else gain, Offset(width + gap / 2, priceY - box.height / 2), box, CornerRadius(4.dp.toPx()))
        drawText(tag, topLeft = Offset(width + gap, priceY - tag.size.height / 2))
    }
}

private fun DrawScope.dot(at: Offset, color: Color, ring: Color) {
    drawCircle(ring, 6.dp.toPx(), at)
    drawCircle(color, 4.dp.toPx(), at)
}
