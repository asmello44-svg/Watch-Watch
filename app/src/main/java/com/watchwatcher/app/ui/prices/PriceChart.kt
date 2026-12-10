package com.watchwatcher.app.ui.prices

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.watchwatcher.app.data.db.PricePointEntity
import com.watchwatcher.app.data.price.Money
import com.watchwatcher.app.ui.common.Fmt

/** Best-price history as a smooth line with a soft fill; median shown as a dashed-free faint line. */
@Composable
fun PriceChart(
    points: List<PricePointEntity>,
    currency: String,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    showLabels: Boolean = true,
) {
    val line = MaterialTheme.colorScheme.primary
    val median = MaterialTheme.colorScheme.tertiary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val data = points.takeLast(120)
    val description = if (data.isEmpty()) "No price history yet" else
        "Price history: from ${Money.format(data.first().bestPrice, currency)} to ${Money.format(data.last().bestPrice, currency)}"
    Column(modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (data.size < 2) {
                drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2f)
                return@Canvas
            }
            val values = data.map { it.bestPrice } + data.mapNotNull { it.medianPrice }
            val min = values.min()
            val max = values.max()
            val range = (max - min).takeIf { it > 0 } ?: 1.0
            val pad = 8.dp.toPx()
            fun x(i: Int) = pad + (size.width - 2 * pad) * i / (data.size - 1)
            fun y(v: Double) = (pad + (size.height - 2 * pad) * (1 - (v - min) / range)).toFloat()

            for (g in 0..3) {
                val gy = pad + (size.height - 2 * pad) * g / 3f
                drawLine(grid.copy(alpha = 0.5f), Offset(pad, gy), Offset(size.width - pad, gy), strokeWidth = 1f)
            }
            val medianPts = data.mapIndexedNotNull { i, p -> p.medianPrice?.let { Offset(x(i), y(it)) } }
            if (medianPts.size >= 2) {
                drawPath(smooth(medianPts), median.copy(alpha = 0.55f), style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
            }
            val pts = data.mapIndexed { i, p -> Offset(x(i), y(p.bestPrice)) }
            val path = smooth(pts)
            val fill = Path().apply {
                addPath(path)
                lineTo(pts.last().x, size.height)
                lineTo(pts.first().x, size.height)
                close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.28f), Color.Transparent)))
            drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawCircle(line, radius = 5.dp.toPx(), center = pts.last())
        }
        if (showLabels && data.size >= 2) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(Fmt.date(data.first().timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Low ${Money.compact(data.minOf { it.bestPrice }, currency)} · High ${Money.compact(data.maxOf { it.bestPrice }, currency)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Fmt.date(data.last().timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun smooth(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val cur = points[i]
        val midX = (prev.x + cur.x) / 2
        cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
    }
}
