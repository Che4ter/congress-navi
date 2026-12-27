package app.congressnavi.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import app.congressnavi.core.model.PlaceKind
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorContrastTest {
    private fun assertReadable(name: String, text: Color, background: Color, least: Double = 4.5) {
        val light = maxOf(text.luminance(), background.luminance()) + 0.05
        val dark = minOf(text.luminance(), background.luminance()) + 0.05
        assertTrue("$name has only ${light / dark}", light / dark >= least)
    }

    private fun check(mode: String, scheme: ColorScheme, colors: CongressColors) {
        assertReadable("$mode text", scheme.onBackground, scheme.background)
        assertReadable("$mode muted text", scheme.onSurfaceVariant, scheme.background)
        assertReadable("$mode muted text on raised", scheme.onSurfaceVariant, scheme.surfaceVariant)
        assertReadable("$mode title bar", scheme.onPrimary, scheme.primary)
        assertReadable("$mode main action", colors.onMe, colors.me)
        assertReadable("$mode frames", colors.line, scheme.background, least = 3.0)
        assertReadable("$mode map names", colors.map.label, colors.map.halo)
        assertReadable("$mode muted map names", colors.map.labelMuted, colors.map.halo)
        assertReadable("$mode walls", colors.map.wall, colors.map.floor.compositeOver(Color.Black), least = 3.0)
        assertReadable("$mode stairs", colors.map.stairs, colors.map.floor, least = 3.0)
        with(colors.map) {
            for ((name, zone) in mapOf("help" to help, "hall" to hall, "bar" to bar, "sessions" to sessions, "project" to project, "service" to service, "food" to food, "aid" to firstAid)) {
                assertReadable("$mode $name", zone.line, floor, least = 3.0)
            }
        }
    }

    @Test
    fun light_everyPair_isReadable() = check("light", lightScheme, lightColors)

    @Test
    fun dark_everyPair_isReadable() = check("dark", darkScheme, darkColors)

    @Test
    fun placeIcons_onTheirColor_areReadable() {
        for (kind in PlaceKind.entries) assertReadable("$kind", Palette.Black, kind.style.color)
    }
}
