package com.luizk.navigator.ui.components

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luizk.navigator.ui.theme.navColors
import java.text.NumberFormat
import java.util.Locale

@Composable
fun formatBytes(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

fun formatCount(n: Long): String = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es")).format(n)

fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return when {
        s < 1 -> "$ms ms"
        s < 60 -> "$s s"
        else -> "${s / 60} min ${s % 60} s"
    }
}

/** Tarjeta de sección sobre surfaceContainer. */
@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

/** La única acción principal de cada vista: relleno con el acento de marca. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.navColors.accentSolid,
            contentColor = MaterialTheme.navColors.onAccentSolid,
        ),
    ) { Text(text) }
}

/** Barra de proporción. [fraction] entre 0 y 1. */
@Composable
fun UsageBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(height)
                .clip(shape)
                .background(MaterialTheme.navColors.accentSolid),
        )
    }
}

/** Logo: brújula dibujada con los colores del tema activo. */
@Composable
fun CompassLogo(modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.onSurface
    val north = MaterialTheme.navColors.accentSolid
    val south = MaterialTheme.colorScheme.onSurfaceVariant
    val hub = MaterialTheme.colorScheme.surface
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.minDimension / 2
        drawCircle(ring, radius = r * 0.88f, center = c, style = Stroke(width = r * 0.12f))
        rotate(35f, c) {
            val needle = r * 0.70f
            val half = r * 0.22f
            drawPath(
                Path().apply {
                    moveTo(c.x, c.y - needle); lineTo(c.x + half, c.y); lineTo(c.x - half, c.y); close()
                },
                north,
            )
            drawPath(
                Path().apply {
                    moveTo(c.x, c.y + needle); lineTo(c.x + half, c.y); lineTo(c.x - half, c.y); close()
                },
                south,
            )
        }
        drawCircle(hub, radius = r * 0.1f, center = c)
    }
}

/** Etiqueta pequeña para marcar entradas (oculto, enlace, sin acceso…). */
@Composable
fun Badge(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}
