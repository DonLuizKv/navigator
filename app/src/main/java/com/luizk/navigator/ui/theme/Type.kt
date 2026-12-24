@file:OptIn(ExperimentalTextApi::class)

package com.luizk.navigator.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.luizk.navigator.R

/*
 * Fuentes variables (licencia OFL, en res/font):
 *  - Noche: Space Grotesk (títulos y cifras) + Inter (texto).
 *  - Papel: Fraunces (títulos y cifras) + Atkinson Hyperlegible Next (texto).
 */
private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

private fun variable(res: Int, vararg extra: FontVariation.Setting) = FontFamily(
    weights.map { w ->
        Font(res, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight), *extra))
    },
)

private val SpaceGrotesk = variable(R.font.space_grotesk)
private val Inter = variable(R.font.inter)
private val Fraunces = variable(R.font.fraunces, FontVariation.Setting("opsz", 48f), FontVariation.Setting("SOFT", 50f))
private val Atkinson = variable(R.font.atkinson_hyperlegible_next)

data class NavigatorFonts(val heading: FontFamily, val body: FontFamily)

internal val NocheFonts = NavigatorFonts(heading = SpaceGrotesk, body = Inter)
internal val PapelFonts = NavigatorFonts(heading = Fraunces, body = Atkinson)

internal fun typographyFor(fonts: NavigatorFonts): Typography {
    val base = Typography()
    fun TextStyle.heading(weight: FontWeight = FontWeight.SemiBold) = copy(fontFamily = fonts.heading, fontWeight = weight)
    fun TextStyle.body() = copy(fontFamily = fonts.body)
    return Typography(
        displayLarge = base.displayLarge.heading(),
        displayMedium = base.displayMedium.heading(),
        displaySmall = base.displaySmall.heading(),
        headlineLarge = base.headlineLarge.heading(),
        headlineMedium = base.headlineMedium.heading(),
        headlineSmall = base.headlineSmall.heading(),
        titleLarge = base.titleLarge.heading(),
        titleMedium = base.titleMedium.body().copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.body().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.body(),
        bodyMedium = base.bodyMedium.body(),
        bodySmall = base.bodySmall.body().copy(lineHeight = 18.sp),
        labelLarge = base.labelLarge.body().copy(fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.body().copy(fontWeight = FontWeight.Medium),
        labelSmall = base.labelSmall.body().copy(fontWeight = FontWeight.Medium),
    )
}
