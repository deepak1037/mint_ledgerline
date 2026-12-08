package app.ledgerline.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ledgerline.core.Money
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class Series(val values: List<Long?>, val color: Color, val fill: Boolean = false, val dashed: Boolean = false, val width: Float = 3f)

/** Round axis bounds and a step, e.g. 0..6000 by 2000. */
private fun niceScale(lo: Double, hi: Double, ticks: Int = 4): Triple<Double, Double, Double> {
    val span = if (hi - lo <= 0) 1.0 else hi - lo
    val raw = span / ticks
    val mag = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * mag }.first { it >= raw }
    return Triple(floor(lo / step) * step, ceil(hi / step) * step, step)
}

/** Line or area chart with an optional y axis and x labels. Values are cents. */
@Composable
fun LineChart(
    series: List<Series>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    axis: Boolean = true,
    zeroBased: Boolean = true,
    refLine: Long? = null,
    refColor: Color = Color.Gray,
    heightDp: Int = 200,
    axisColor: Color = L.colors.muted,
    gridColor: Color = L.colors.line,
    yFormat: (Long) -> String = { Money.short(it) },
) {
    val tm = rememberTextMeasurer()
    val style = TextStyle(fontSize = 11.sp, color = axisColor)
    Canvas(modifier.fillMaxWidth().height(heightDp.dp)) {
        val all = series.flatMap { s -> s.values.filterNotNull() } + listOfNotNull(refLine)
        if (all.isEmpty()) return@Canvas
        val (lo, hi, step) = niceScale(if (zeroBased) min(0.0, all.min().toDouble()) else all.min().toDouble(), all.max().toDouble())
        val left = if (axis) 44.dp.toPx() else 0f
        val bottom = if (labels.isNotEmpty()) 20.dp.toPx() else 0f
        val top = 8.dp.toPx(); val right = 6.dp.toPx()
        val w = size.width - left - right; val h = size.height - top - bottom
        val n = series.maxOf { it.values.size }.coerceAtLeast(2)
        fun x(i: Int) = left + i * w / (n - 1)
        fun y(v: Double) = top + h * (1 - ((v - lo) / (hi - lo)).toFloat())
        if (axis) {
            var v = lo
            while (v <= hi + 1e-6) {
                drawLine(gridColor, Offset(left, y(v)), Offset(size.width - right, y(v)), 1f)
                val t = tm.measure(yFormat(v.toLong()), style)
                drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2))
                v += step
            }
        }
        if (labels.isNotEmpty()) {
            val every = max(1, ceil(labels.size / (w / 56.dp.toPx())).toInt())
            labels.forEachIndexed { i, s ->
                if (i % every != 0 && i != labels.lastIndex) return@forEachIndexed
                if (i != labels.lastIndex && labels.lastIndex - i < every) return@forEachIndexed
                val t = tm.measure(s, style)
                val px = (x(i * (n - 1) / max(1, labels.lastIndex)) - t.size.width / 2).coerceIn(left, size.width - t.size.width)
                drawText(t, topLeft = Offset(px, size.height - t.size.height))
            }
        }
        refLine?.let {
            drawLine(refColor, Offset(left, y(it.toDouble())), Offset(size.width - right, y(it.toDouble())), 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
        for (s in series) {
            val pts = s.values.mapIndexedNotNull { i, v -> v?.let { Offset(x(i), y(it.toDouble())) } }
            if (pts.size < 2) continue
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            if (s.fill) {
                val area = Path().apply { addPath(path); lineTo(pts.last().x, y(max(lo, 0.0))); lineTo(pts.first().x, y(max(lo, 0.0))); close() }
                drawPath(area, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.35f), s.color.copy(alpha = 0.02f)), startY = top, endY = top + h))
            }
            drawPath(path, s.color, style = Stroke(s.width.dp.toPx() / 1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round,
                pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) else null))
            if (!s.dashed) drawCircle(s.color, 4.dp.toPx(), pts.last())
        }
    }
}

/** Vertical bars per label; several series sit side by side. */
@Composable
fun BarChart(
    labels: List<String>,
    series: List<Pair<List<Long>, Color>>,
    modifier: Modifier = Modifier,
    average: Long? = null,
    highlightLast: Boolean = false,
    heightDp: Int = 220,
) {
    val tm = rememberTextMeasurer()
    val muted = L.colors.muted; val grid = L.colors.line
    val style = TextStyle(fontSize = 11.sp, color = muted)
    Canvas(modifier.fillMaxWidth().height(heightDp.dp)) {
        val all = series.flatMap { it.first } + listOfNotNull(average)
        val (lo, hi, step) = niceScale(0.0, max(1.0, all.maxOrNull()?.toDouble() ?: 1.0))
        val left = 44.dp.toPx(); val bottom = 20.dp.toPx(); val top = 8.dp.toPx()
        val w = size.width - left; val h = size.height - top - bottom
        fun y(v: Double) = top + h * (1 - ((v - lo) / (hi - lo)).toFloat())
        var v = lo
        while (v <= hi + 1e-6) {
            drawLine(grid, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = tm.measure(Money.short(v.toLong()), style)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2))
            v += step
        }
        val n = labels.size.coerceAtLeast(1)
        val gw = w / n
        val k = series.size.coerceAtLeast(1)
        val bw = min(28.dp.toPx(), gw * 0.7f / k)
        labels.forEachIndexed { i, s ->
            series.forEachIndexed { j, (vals, color) ->
                val value = vals.getOrNull(i) ?: 0L
                val c = if (highlightLast && i != labels.lastIndex) color.copy(alpha = 0.55f) else color
                val x0 = left + i * gw + (gw - bw * k) / 2 + j * bw
                val yy = y(value.toDouble())
                drawRoundRect(c, Offset(x0 + 1, yy), Size(bw - 2, y(0.0) - yy), CornerRadius(4.dp.toPx()))
            }
            val t = tm.measure(s, style)
            if (gw > t.size.width + 2 || i % 2 == 0) drawText(t, topLeft = Offset(left + i * gw + (gw - t.size.width) / 2, size.height - t.size.height))
        }
        average?.let {
            drawLine(muted, Offset(left, y(it.toDouble())), Offset(size.width, y(it.toDouble())), 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
            val t = tm.measure("avg ${Money.short(it)}", style)
            drawText(t, topLeft = Offset(size.width - t.size.width, y(it.toDouble()) - t.size.height - 2))
        }
    }
}

/** Donut of shares; the hole holds whatever the caller draws on top. */
@Composable
fun Donut(slices: List<Pair<Long, Color>>, modifier: Modifier = Modifier, track: Color = L.colors.track) {
    Canvas(modifier) {
        val total = slices.sumOf { it.first }.toFloat()
        val stroke = size.minDimension * 0.14f
        val d = size.minDimension - stroke
        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
        drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
        if (total <= 0f) return@Canvas
        var start = -90f
        slices.forEach { (v, c) ->
            val sweep = 360f * v / total
            drawArc(c, start, max(0f, sweep - 1.2f), false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Butt))
            start += sweep
        }
    }
}

/** Half-circle gauge from 300 to 850 for credit scores. */
@Composable
fun ScoreDial(score: Int, modifier: Modifier = Modifier) {
    val bands = listOf(579 to Color(0xFFD0105C), 669 to Color(0xFFF59F00), 739 to Color(0xFFFAB005), 799 to Color(0xFF4DABF7), 850 to Color(0xFF1D7FA6))
    val ink = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    Canvas(modifier) {
        val stroke = 18.dp.toPx()
        val d = min(size.width, size.height * 2) - stroke
        val tl = Offset((size.width - d) / 2, stroke / 2)
        var from = 300
        bands.forEach { (to, c) ->
            val s = 180f + 180f * (from - 300) / 550f
            drawArc(c, s, 180f * (to - from) / 550f - 1f, false, tl, Size(d, d), style = Stroke(stroke))
            from = to
        }
        val a = Math.toRadians(180.0 + 180.0 * (score.coerceIn(300, 850) - 300) / 550.0)
        val c = Offset(size.width / 2, tl.y + d / 2)
        val r = d / 2
        drawCircle(ink, stroke * 0.55f, Offset(c.x + (r * kotlin.math.cos(a)).toFloat(), c.y + (r * kotlin.math.sin(a)).toFloat()))
        drawCircle(Color.White, stroke * 0.3f, Offset(c.x + (r * kotlin.math.cos(a)).toFloat(), c.y + (r * kotlin.math.sin(a)).toFloat()))
    }
}

@Suppress("unused")
private fun DrawScope.noop() {}
