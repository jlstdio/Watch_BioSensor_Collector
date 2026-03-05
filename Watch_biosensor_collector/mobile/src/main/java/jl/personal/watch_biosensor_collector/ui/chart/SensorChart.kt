package jl.personal.watch_biosensor_collector.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp
import jl.personal.watch_biosensor_collector.data.SensorDataPoint
import kotlin.math.abs

private val CHART_COLORS = listOf(
    Color(0xFFFF6B6B), // Red
    Color(0xFF4ECB71), // Green
    Color(0xFF54A0FF), // Blue
    Color(0xFFFFD93D), // Yellow
    Color(0xFFA29BFE), // Purple
    Color(0xFFFF9FF3), // Pink
    Color(0xFF00D2D3), // Cyan
    Color(0xFFFF9F43), // Orange
    Color(0xFF10AC84), // Teal
    Color(0xFFEE5A24), // Dark Orange
    Color(0xFF0984E3), // Bright Blue
    Color(0xFF6C5CE7), // Violet
    Color(0xFFB8E994), // Light Green
    Color(0xFFFD79A8), // Light Pink
    Color(0xFFDFE6E9), // Light Gray
    Color(0xFFFFCCCC)  // Pale Red
)

private val AXIS_LABELS = listOf(
    "X", "Y", "Z", "W",
    "V4", "V5", "V6", "V7",
    "V8", "V9", "V10", "V11",
    "V12", "V13", "V14", "V15"
)

@Composable
fun SensorChart(
    dataPoints: List<SensorDataPoint>,
    isEventBased: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val canvasWidth = size.width
        val canvasHeight = size.height

        // Background
        drawRect(Color(0xFF1A1A2E))

        if (dataPoints.isEmpty()) {
            if (isEventBased) {
                drawEventBasedText(canvasWidth, canvasHeight)
            } else {
                drawWaitingText(canvasWidth, canvasHeight)
            }
            return@Canvas
        }

        val numAxes = dataPoints.first().values.size
        val padding = 48f
        val chartWidth = canvasWidth - padding * 2
        val chartHeight = canvasHeight - padding * 1.5f

        // Find global min/max across all axes
        var globalMin = Float.MAX_VALUE
        var globalMax = -Float.MAX_VALUE
        dataPoints.forEach { point ->
            point.values.forEach { v ->
                if (v < globalMin) globalMin = v
                if (v > globalMax) globalMax = v
            }
        }

        // Add some margin
        val range = (globalMax - globalMin).coerceAtLeast(0.001f)
        globalMin -= range * 0.05f
        globalMax += range * 0.05f
        val valueRange = globalMax - globalMin

        // Draw grid lines
        drawGridLines(padding, chartWidth, chartHeight, globalMin, globalMax)

        // Draw data lines for each axis
        val pointCount = dataPoints.size
        for (axisIndex in 0 until numAxes) {
            val color = CHART_COLORS[axisIndex % CHART_COLORS.size]
            val path = Path()
            var started = false

            dataPoints.forEachIndexed { index, point ->
                if (axisIndex < point.values.size) {
                    val x = padding + (index.toFloat() / (pointCount - 1).coerceAtLeast(1)) * chartWidth
                    val normalizedY = (point.values[axisIndex] - globalMin) / valueRange
                    val y = padding + chartHeight - normalizedY * chartHeight

                    if (!started) {
                        path.moveTo(x, y)
                        started = true
                    } else {
                        path.lineTo(x, y)
                    }
                }
            }

            drawPath(path, color, style = Stroke(width = 1.5f))
        }

        // Draw axis labels (legend)
        drawLegend(numAxes, canvasWidth, canvasHeight, padding)
    }
}

private fun DrawScope.drawWaitingText(canvasWidth: Float, canvasHeight: Float) {
    val paint = android.graphics.Paint().apply {
        color = android.graphics.Color.GRAY
        textSize = 14.sp.toPx()
        textAlign = android.graphics.Paint.Align.CENTER
        isAntiAlias = true
    }
    drawContext.canvas.nativeCanvas.drawText(
        "Waiting for data...",
        canvasWidth / 2,
        canvasHeight / 2,
        paint
    )
}

private fun DrawScope.drawEventBasedText(canvasWidth: Float, canvasHeight: Float) {
    val titlePaint = android.graphics.Paint().apply {
        color = android.graphics.Color.argb(255, 255, 200, 100)
        textSize = 13.sp.toPx()
        textAlign = android.graphics.Paint.Align.CENTER
        isAntiAlias = true
    }
    val subtitlePaint = android.graphics.Paint().apply {
        color = android.graphics.Color.GRAY
        textSize = 11.sp.toPx()
        textAlign = android.graphics.Paint.Align.CENTER
        isAntiAlias = true
    }
    drawContext.canvas.nativeCanvas.drawText(
        "Event-based sensor",
        canvasWidth / 2,
        canvasHeight / 2 - 10f,
        titlePaint
    )
    drawContext.canvas.nativeCanvas.drawText(
        "Waiting for trigger event...",
        canvasWidth / 2,
        canvasHeight / 2 + 15f,
        subtitlePaint
    )
}

private fun DrawScope.drawGridLines(
    padding: Float,
    chartWidth: Float,
    chartHeight: Float,
    minValue: Float,
    maxValue: Float
) {
    val gridColor = Color(0xFF2D2D44)
    val textPaint = android.graphics.Paint().apply {
        color = android.graphics.Color.GRAY
        textSize = 9.sp.toPx()
        textAlign = android.graphics.Paint.Align.RIGHT
        isAntiAlias = true
    }

    // Horizontal grid lines
    for (i in 0..4) {
        val y = padding + (i.toFloat() / 4) * chartHeight
        drawLine(gridColor, Offset(padding, y), Offset(padding + chartWidth, y), 0.5f)
        val value = maxValue - (i.toFloat() / 4) * (maxValue - minValue)
        drawContext.canvas.nativeCanvas.drawText(
            formatValue(value),
            padding - 4f,
            y + 4f,
            textPaint
        )
    }

    // Vertical grid lines
    for (i in 0..4) {
        val x = padding + (i.toFloat() / 4) * chartWidth
        drawLine(gridColor, Offset(x, padding), Offset(x, padding + chartHeight), 0.5f)
    }
}

private fun DrawScope.drawLegend(
    numAxes: Int,
    canvasWidth: Float,
    canvasHeight: Float,
    padding: Float
) {
    if (numAxes <= 1) return

    val textPaint = android.graphics.Paint().apply {
        textSize = 9.sp.toPx()
        textAlign = android.graphics.Paint.Align.LEFT
        isAntiAlias = true
    }

    val legendY = canvasHeight - 4f
    val spacing = 45f
    val startX = padding

    for (i in 0 until numAxes.coerceAtMost(CHART_COLORS.size)) {
        val x = startX + i * spacing
        if (x + spacing > canvasWidth) break

        val color = CHART_COLORS[i % CHART_COLORS.size]

        // Color indicator line
        drawLine(
            color,
            Offset(x, legendY - 4f),
            Offset(x + 14f, legendY - 4f),
            strokeWidth = 3f
        )

        // Label
        textPaint.color = android.graphics.Color.argb(
            255,
            (color.red * 255).toInt(),
            (color.green * 255).toInt(),
            (color.blue * 255).toInt()
        )
        drawContext.canvas.nativeCanvas.drawText(
            AXIS_LABELS[i],
            x + 17f,
            legendY,
            textPaint
        )
    }
}

private fun formatValue(value: Float): String {
    return when {
        value == 0f -> "0"
        abs(value) >= 10000 -> String.format("%.0f", value)
        abs(value) >= 100 -> String.format("%.0f", value)
        abs(value) >= 1 -> String.format("%.1f", value)
        abs(value) >= 0.01f -> String.format("%.2f", value)
        else -> String.format("%.3f", value)
    }
}
