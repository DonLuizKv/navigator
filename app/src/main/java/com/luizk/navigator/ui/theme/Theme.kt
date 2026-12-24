package com.luizk.navigator.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.luizk.navigator.data.ThemeMode

private val LocalNavigatorColors = staticCompositionLocalOf { NocheExtra }
private val LocalNavigatorFonts = staticCompositionLocalOf { NocheFonts }

val MaterialTheme.navColors: NavigatorColors
    @Composable @ReadOnlyComposable get() = LocalNavigatorColors.current

val MaterialTheme.navFonts: NavigatorFonts
    @Composable @ReadOnlyComposable get() = LocalNavigatorFonts.current

/** Estilo para cifras (tamaños, contadores): fuente de títulos con números tabulares. */
val MaterialTheme.figures: TextStyle
    @Composable @ReadOnlyComposable get() = typography.titleMedium.copy(
        fontFamily = navFonts.heading,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum",
    )

@Composable
fun isNocheActive(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SISTEMA -> isSystemInDarkTheme()
    ThemeMode.NOCHE -> true
    ThemeMode.PAPEL -> false
}

@Composable
fun NavigatorTheme(noche: Boolean, content: @Composable () -> Unit) {
    val fonts = if (noche) NocheFonts else PapelFonts
    val typography = remember(fonts) { typographyFor(fonts) }
    CompositionLocalProvider(
        LocalNavigatorColors provides if (noche) NocheExtra else PapelExtra,
        LocalNavigatorFonts provides fonts,
    ) {
        MaterialTheme(
            colorScheme = if (noche) NocheScheme else PapelScheme,
            typography = typography,
            content = content,
        )
    }
}
