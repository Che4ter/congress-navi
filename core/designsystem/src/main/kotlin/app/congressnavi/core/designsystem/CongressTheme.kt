package app.congressnavi.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

private val LocalCongressColors = staticCompositionLocalOf { lightColors }

/** Everything has square corners. */
private val Square = RoundedCornerShape(CornerSize(0.dp))

private val squareShapes = Shapes(
    extraSmall = Square,
    small = Square,
    medium = Square,
    large = Square,
    extraLarge = Square,
    largeIncreased = Square,
    extraLargeIncreased = Square,
    extraExtraLarge = Square,
)

private val cyrillic = setOf("ru", "uk")

/** The look of the 40C3, light or dark as the system says. With [simpleFont] all texts use the font of the system. */
@Composable
public fun CongressTheme(simpleFont: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalCongressColors provides if (dark) darkColors else lightColors) {
        MaterialExpressiveTheme(
            colorScheme = if (dark) darkScheme else lightScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = squareShapes,
            typography = when {
                simpleFont -> simpleTypography
                LocalConfiguration.current.locales[0].language in cyrillic -> cyrillicTypography
                else -> latinTypography
            },
        ) {
            // Most of the app draws its own frames instead of a Surface, which would set this.
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onBackground,
                // A ring that one can see from the sofa. The usual tint is far too weak on yellow.
                LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
                content = content,
            )
        }
    }
}

/** What the theme adds to `MaterialTheme`. */
public object CongressTheme {
    /** The colours with a fixed meaning, for the current mode. */
    public val colors: CongressColors
        @Composable @ReadOnlyComposable get() = LocalCongressColors.current
}
