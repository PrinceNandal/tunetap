package org.tunetap.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.tunetap.R

/*
 * One variable typeface, Bricolage Grotesque (OFL), used two ways:
 * condensed and heavy at display optical size for headlines, normal width at
 * text optical size for everything you read.
 */

@OptIn(ExperimentalTextApi::class)
private fun bricolage(weight: Int, width: Float, opticalSize: Float) = Font(
    R.font.bricolage,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(
        FontVariation.weight(weight),
        FontVariation.width(width),
        FontVariation.Setting("opsz", opticalSize),
    ),
)

private val Display = FontFamily(
    bricolage(700, 75f, 96f),
    bricolage(800, 75f, 96f),
)

private val Text = FontFamily(
    bricolage(400, 100f, 14f),
    bricolage(500, 100f, 14f),
    bricolage(600, 100f, 14f),
    bricolage(700, 100f, 24f),
)

@Immutable
data class TuneTapType(
    /** The countdown. */
    val numeral: TextStyle,
    /** One state, said in two or three words. */
    val headline: TextStyle,
    val title: TextStyle,
    val button: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    val small: TextStyle,
    /** Upper-case, tracked-out labels above headlines. */
    val eyebrow: TextStyle,
    val material: Typography,
)

private val tabular = "tnum"

val DefaultType = TuneTapType(
    numeral = TextStyle(fontFamily = Display, fontWeight = FontWeight(800), fontSize = 148.sp, lineHeight = 132.sp, letterSpacing = (-0.04).em, fontFeatureSettings = tabular),
    headline = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 68.sp, lineHeight = 62.sp, letterSpacing = (-0.02).em),
    title = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 32.sp, letterSpacing = (-0.01).em),
    button = TextStyle(fontFamily = Display, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 26.sp, fontFeatureSettings = tabular),
    body = TextStyle(fontFamily = Text, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    bodyStrong = TextStyle(fontFamily = Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    small = TextStyle(fontFamily = Text, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    eyebrow = TextStyle(fontFamily = Text, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.14.em),
    material = Typography().let { t ->
        Typography(
            bodyLarge = t.bodyLarge.copy(fontFamily = Text),
            bodyMedium = t.bodyMedium.copy(fontFamily = Text),
            bodySmall = t.bodySmall.copy(fontFamily = Text),
            labelLarge = t.labelLarge.copy(fontFamily = Text, fontWeight = FontWeight.SemiBold),
            labelMedium = t.labelMedium.copy(fontFamily = Text),
            titleMedium = t.titleMedium.copy(fontFamily = Text, fontWeight = FontWeight.SemiBold),
        )
    },
)

internal val LocalType = staticCompositionLocalOf { DefaultType }
