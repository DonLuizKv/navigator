package com.luizk.navigator.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.luizk.navigator.ui.theme.figures
import com.luizk.navigator.ui.theme.navColors
import com.luizk.navigator.ui.theme.navFonts

/**
 * Indicador de almacenamiento con forma de bisel de brújula. El arco sólido es lo escaneado,
 * el translúcido lo usado que el escaneo no cubre y el riel lo libre. Mientras se escanea,
 * un barrido de radar recorre el riel.
 */
@Composable
fun StorageDial(
    usedFraction: Float,
    scannedFraction: Float?,
    scanning: Boolean,
    headline: String,
    caption: String,
    detail: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    val used by animateFloatAsState(usedFraction.coerceIn(0f, 1f), tween(1400, easing = FastOutSlowInEasing), label = "usado")
    val scanned by animateFloatAsState((scannedFraction ?: 0f).coerceIn(0f, 1f), tween(1400, 200, FastOutSlowInEasing), label = "escaneado")
    val sweep = rememberInfiniteTransition(label = "radar")
    val radar by sweep.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "giro",
    )

    val accent = MaterialTheme.navColors.accentSolid
    val accentText = MaterialTheme.navColors.accentText
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val ticks = MaterialTheme.colorScheme.onSurfaceVariant
    val needle = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val northStyle = MaterialTheme.typography.labelLarge.copy(color = accentText, fontFamily = MaterialTheme.navFonts.heading)

    Box(
        modifier
            .aspectRatio(1f)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val c = Offset(size.width / 2, size.height / 2)

            drawBezel(c, r, ticks)
            val label = measurer.measure("N", northStyle)
            drawText(label, topLeft = Offset(c.x - label.size.width / 2f, c.y - r * 0.86f - label.size.height / 2f))

            val ringR = r * 0.70f
            val stroke = r * 0.10f
            val arcSize = Size(ringR * 2, ringR * 2)
            val topLeft = Offset(c.x - ringR, c.y - ringR)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))

            if (scanning) {
                rotate(radar, c) {
                    drawArc(
                        Brush.sweepGradient(
                            0f to Color.Transparent,
                            0.85f to accent.copy(alpha = 0.10f),
                            1f to accent.copy(alpha = 0.55f),
                            center = c,
                        ),
                        startAngle = -90f + 360f * 0.70f,
                        sweepAngle = 360f * 0.30f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(stroke),
                    )
                }
            }

            if (used > 0f) {
                drawArc(accent.copy(alpha = 0.38f), -90f, 360f * used, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            if (scanned > 0f) {
                drawArc(accent, -90f, 360f * scanned.coerceAtMost(used), false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }

            // Marcador triangular de brújula que apunta al extremo de lo usado.
            if (used > 0f) {
                rotate(360f * used, c) {
                    val tipY = c.y - ringR - stroke * 0.65f
                    val baseY = c.y - ringR - stroke * 1.55f
                    val half = stroke * 0.42f
                    drawPath(
                        Path().apply {
                            moveTo(c.x, tipY)
                            lineTo(c.x + half, baseY)
                            lineTo(c.x - half, baseY)
                            close()
                        },
                        needle,
                    )
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                headline,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                caption.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = accentText,
            )
            Text(
                detail,
                style = MaterialTheme.figures.copy(textAlign = TextAlign.Center),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun DrawScope.drawBezel(c: Offset, r: Float, color: Color) {
    for (i in 0 until 72) {
        val deg = i * 5f
        val (len, width, alpha) = when {
            i % 18 == 0 -> Triple(0.10f, 2.5f, 0.9f)
            i % 6 == 0 -> Triple(0.07f, 1.8f, 0.7f)
            else -> Triple(0.04f, 1.1f, 0.45f)
        }
        if (i == 0) continue // Hueco para la "N".
        rotate(deg, c) {
            drawLine(
                color.copy(alpha = alpha),
                start = Offset(c.x, c.y - r * 0.98f),
                end = Offset(c.x, c.y - r * (0.98f - len)),
                strokeWidth = width.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}
