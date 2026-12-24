package com.luizk.navigator.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/*
 * Primitivos. Solo se usan en este archivo; los componentes usan MaterialTheme.colorScheme
 * o MaterialTheme.navColors. Las superficies intermedias se derivaron mezclando los colores
 * base en RGB lineal y su contraste se midió (WCAG 2.x) con el par real en que se usan.
 */
private object Noche {
    val Base = Color(0xFF2C3540)          // 60 %
    val Texto = Color(0xFFDCE7F0)         // 30 %
    val Acento = Color(0xFFFFD21F)        // 10 %
    val Lowest = Color(0xFF252D37)
    val Low = Color(0xFF333C46)
    val Container = Color(0xFF3A424C)
    val High = Color(0xFF434B54)
    val Highest = Color(0xFF4B525B)
    val TextoSecundario = Color(0xFFCDD8E0) // 8.57:1 sobre Base, 5.45:1 sobre Highest
    val Borde = Color(0xFFABB4BC)           // 5.91:1 sobre Base
    val BordeSuave = Color(0xFF7B838B)
    val SecundarioContenedor = Color(0xFF505860)
    val AcentoContenedor = Color(0xFF62583E)
}

private object Papel {
    val Base = Color(0xFFECE6DC)          // 60 %
    val Texto = Color(0xFF050505)         // 30 %
    val Acento = Color(0xFFE65BC4)        // 10 %: 2.54:1 sobre Base, solo como relleno
    val AcentoTexto = Color(0xFFA52C8A)   // 5.09:1 sobre Base, para texto e iconos
    val Lowest = Color(0xFFF7F4F0)
    val Low = Color(0xFFF1EDE5)
    val Container = Color(0xFFE8E2D9)
    val High = Color(0xFFE6E0D6)
    val Highest = Color(0xFFE2DDD3)
    val TextoSecundario = Color(0xFF5A5753) // 5.79:1 sobre Base
    val Borde = Color(0xFF7F7B76)           // 3.39:1 sobre Base
    val BordeSuave = Color(0xFFD6D0C7)
    val SecundarioContenedor = Color(0xFFDFD9D0)
    val AcentoContenedor = Color(0xFFEAC9D5)
}

/** Roles que Material 3 no cubre. */
@Immutable
data class NavigatorColors(
    /** Relleno del acento de marca (botón principal, barras de progreso, uso). */
    val accentSolid: Color,
    val onAccentSolid: Color,
    /** Acento legible como texto o icono sobre las superficies. */
    val accentText: Color,
)

internal val NocheScheme: ColorScheme = darkColorScheme(
    primary = Noche.Acento,
    onPrimary = Noche.Base,
    primaryContainer = Noche.AcentoContenedor,
    onPrimaryContainer = Noche.Texto,
    secondary = Noche.Texto,
    onSecondary = Noche.Base,
    secondaryContainer = Noche.SecundarioContenedor,
    onSecondaryContainer = Noche.Texto,
    tertiary = Noche.Acento,
    onTertiary = Noche.Base,
    background = Noche.Base,
    onBackground = Noche.Texto,
    surface = Noche.Base,
    onSurface = Noche.Texto,
    surfaceVariant = Noche.High,
    onSurfaceVariant = Noche.TextoSecundario,
    surfaceTint = Noche.Base,
    surfaceDim = Noche.Lowest,
    surfaceBright = Noche.Highest,
    surfaceContainerLowest = Noche.Lowest,
    surfaceContainerLow = Noche.Low,
    surfaceContainer = Noche.Container,
    surfaceContainerHigh = Noche.High,
    surfaceContainerHighest = Noche.Highest,
    inverseSurface = Noche.Texto,
    inverseOnSurface = Noche.Base,
    inversePrimary = Color(0xFF6E5A00),
    outline = Noche.Borde,
    outlineVariant = Noche.BordeSuave,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

internal val NocheExtra = NavigatorColors(
    accentSolid = Noche.Acento,
    onAccentSolid = Noche.Base,
    accentText = Noche.Acento,
)

internal val PapelScheme: ColorScheme = lightColorScheme(
    primary = Papel.AcentoTexto,
    onPrimary = Color.White,
    primaryContainer = Papel.Acento,
    onPrimaryContainer = Papel.Texto,
    secondary = Papel.Texto,
    onSecondary = Papel.Base,
    secondaryContainer = Papel.SecundarioContenedor,
    onSecondaryContainer = Papel.Texto,
    tertiary = Papel.AcentoTexto,
    onTertiary = Color.White,
    background = Papel.Base,
    onBackground = Papel.Texto,
    surface = Papel.Base,
    onSurface = Papel.Texto,
    surfaceVariant = Papel.High,
    onSurfaceVariant = Papel.TextoSecundario,
    surfaceTint = Papel.Base,
    surfaceDim = Papel.Highest,
    surfaceBright = Papel.Lowest,
    surfaceContainerLowest = Papel.Lowest,
    surfaceContainerLow = Papel.Low,
    surfaceContainer = Papel.Container,
    surfaceContainerHigh = Papel.High,
    surfaceContainerHighest = Papel.Highest,
    inverseSurface = Papel.Texto,
    inverseOnSurface = Papel.Base,
    inversePrimary = Papel.Acento,
    outline = Papel.Borde,
    outlineVariant = Papel.BordeSuave,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

internal val PapelExtra = NavigatorColors(
    accentSolid = Papel.Acento,
    onAccentSolid = Papel.Texto,
    accentText = Papel.AcentoTexto,
)
