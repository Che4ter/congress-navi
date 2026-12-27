package app.congressnavi.core.designsystem

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** The pixel font of the 40C3, for titles, distances and names. SIL Open Font License. */
private val Jersey = FontFamily(Font(R.font.jersey_10))

/** Looks much the same and has Cyrillic letters, which Jersey 10 lacks. SIL Open Font License. */
private val Handjet = FontFamily(Font(R.font.handjet_cyrillic))

/** For everything one reads. MIT and Bitstream Vera License. */
private val Hack = FontFamily(Font(R.font.hack_regular), Font(R.font.hack_bold, FontWeight.Bold))

internal val latinTypography = typographyOf(Jersey)

internal val cyrillicTypography = typographyOf(Handjet)

private fun typographyOf(titles: FontFamily) = Typography(
    displayLarge = title(titles, 60, 56),
    displayMedium = title(titles, 46, 44),
    displaySmall = title(titles, 40, 38),
    headlineLarge = title(titles, 36, 34),
    headlineMedium = title(titles, 30, 30),
    headlineSmall = title(titles, 28, 28),
    titleLarge = title(titles, 26, 26),
    titleMedium = title(titles, 22, 22),
    titleSmall = title(titles, 20, 20),
    bodyLarge = text(16, 23),
    bodyMedium = text(14, 20),
    bodySmall = text(13, 18),
    labelLarge = text(14, 20, FontWeight.Bold),
    labelMedium = text(13, 18, FontWeight.Bold),
    labelSmall = text(13, 17),
)

private fun title(family: FontFamily, size: Int, line: Int) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.025.em)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Hack, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)
