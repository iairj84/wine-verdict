package com.wineverdict.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wineverdict.app.R

/*
 * The brand is a cellar ledger: warm paper, one claret label, a brass rule.
 *
 * Claret is not a background colour. It is what the app stamps on the things it is sure about:
 * the cellar's numbers, the primary action, the verdict. Everything else is paper and ink, with
 * hairlines doing the dividing that shadows used to do.
 */
private val Paper = Color(0xFFF7F2E9)
private val PaperRaised = Color(0xFFFFFDF9)
private val Ink = Color(0xFF17110F)
private val InkSoft = Color(0xFF5C5149)
private val Claret = Color(0xFF6E1A2A)
private val ClaretDeep = Color(0xFF47101A)
private val ClaretPale = Color(0xFFF2DDE0)
private val Brass = Color(0xFF8A6A34)
private val BrassPale = Color(0xFFF2E6CC)
private val Rule = Color(0xFFE0D4C6)

private val LightColors = lightColorScheme(
    primary = Claret,
    onPrimary = Color(0xFFFFFBF5),
    primaryContainer = ClaretPale,
    onPrimaryContainer = ClaretDeep,
    secondary = Brass,
    onSecondary = Color(0xFFFFFBF5),
    secondaryContainer = BrassPale,
    onSecondaryContainer = Color(0xFF2E2410),
    // No third hue. Brass is the only second accent, and quiet text is ink, not a colour.
    tertiary = Brass,
    onTertiary = Color(0xFFFFFBF5),
    tertiaryContainer = BrassPale,
    onTertiaryContainer = Color(0xFF2E2410),
    background = Paper,
    onBackground = Ink,
    surface = PaperRaised,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFE7DB),
    onSurfaceVariant = InkSoft,
    // Dark enough to read as text on paper (4.6-5.1:1), still a step lighter than onSurfaceVariant.
    outline = Color(0xFF75655A),
    outlineVariant = Rule,
    error = Color(0xFF96242A),
    onError = Color(0xFFFFFBF5),
    errorContainer = Color(0xFFF6DCDB),
    onErrorContainer = Color(0xFF450A0D)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFEBB2BC),
    onPrimary = Color(0xFF3D0C16),
    primaryContainer = Color(0xFF5A1524),
    onPrimaryContainer = Color(0xFFF8DDE1),
    secondary = Color(0xFFDCBE87),
    onSecondary = Color(0xFF33280F),
    secondaryContainer = Color(0xFF3E3215),
    onSecondaryContainer = Color(0xFFF2E6CC),
    tertiary = Color(0xFFDCBE87),
    onTertiary = Color(0xFF33280F),
    tertiaryContainer = Color(0xFF3E3215),
    onTertiaryContainer = Color(0xFFF2E6CC),
    background = Color(0xFF12100F),
    onBackground = Color(0xFFF1E7E0),
    surface = Color(0xFF1C1715),
    onSurface = Color(0xFFF1E7E0),
    surfaceVariant = Color(0xFF2C2523),
    onSurfaceVariant = Color(0xFFD5C8BE),
    outline = Color(0xFF9E8F85),
    outlineVariant = Color(0xFF463D38),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF4A0F12),
    onErrorContainer = Color(0xFFFFDAD6)
)

/*
 * Two faces, each doing one job.
 *
 * Instrument Serif is the label: high-contrast, tight, unapologetic at display sizes, and only ever
 * set at book weight — the sizes carry the hierarchy, the way a wine label does. Barlow is the
 * ledger: a low-contrast grotesque that stays legible at 11sp, and carries the figures.
 *
 * Both ship inside the APK. `FontFamily.Serif` was the platform's generic alias, which resolves to
 * a different face on every manufacturer's phone; the app's most distinctive idea cannot be
 * whatever the device happens to prefer.
 */
private val Label = FontFamily(Font(R.font.instrument_serif_regular, FontWeight.Normal))

private val Ledger = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold)
)

/**
 * Tabular figures on everything numerable.
 *
 * A count that changes from 9 to 10 must not shove the rest of its line sideways, and a column of
 * prices should line up on the decimal without the app knowing where it is. Barlow carries the
 * feature; the serif does not, which is why every number is set in the ledger face.
 */
private fun TextStyle.tabular() = copy(fontFeatureSettings = "tnum")

private val WineVerdictTypography = Typography(
    // Display and headline: the label. Book weight, tightened as the size grows.
    displayLarge = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 52.sp,
        lineHeight = 56.sp,
        letterSpacing = (-1.0).sp
    ),
    displayMedium = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.8).sp
    ),
    displaySmall = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 38.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.6).sp
    ),
    headlineLarge = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = Label,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    // Title and below: the ledger. Sans, so figures are tabular and 11sp stays readable.
    titleLarge = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp
    ).tabular(),
    titleMedium = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.0.sp
    ).tabular(),
    titleSmall = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ).tabular(),
    bodyLarge = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.0.sp
    ).tabular(),
    bodyMedium = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 21.sp,
        letterSpacing = 0.1.sp
    ).tabular(),
    bodySmall = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.15.sp
    ).tabular(),
    labelLarge = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp
    ).tabular(),
    labelMedium = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ).tabular(),
    labelSmall = TextStyle(
        fontFamily = Ledger,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.5.sp
    ).tabular()
)

// A 4dp ladder, so a corner is either a stamp or a page and never a third thing in between.
private val WineVerdictShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun WineVerdictTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = WineVerdictTypography,
        shapes = WineVerdictShapes,
        content = content
    )
}
