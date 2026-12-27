package app.congressnavi.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** Colors with a fixed meaning that Material has no role for. */
public data class CongressColors(
    /** Reserved for the visitor, their way and the one main action of a screen. */
    val me: Color,
    /** Text and icons on [me], and the outline around it. */
    val onMe: Color,
    /** The frame around every box. */
    val line: Color,
    /** The light text on black areas, whatever the mode. */
    val onBlack: Color,
    val map: MapColors,
)

/** The colours of the floor plan. */
public data class MapColors(
    val outside: Color,
    val outsideDot: Color,
    val floor: Color,
    val floorSide: Color,
    val assembly: Color,
    val assemblyLine: Color,
    val closed: Color,
    val closedHatch: Color,
    val wall: Color,
    val wallSide: Color,
    val stairs: Color,
    val obstacle: Color,
    val obstacleSide: Color,
    /** Text on the plan and the glow behind it. */
    val label: Color,
    val labelMuted: Color,
    val halo: Color,
    val help: ZoneColors,
    val hall: ZoneColors,
    val bar: ZoneColors,
    val sessions: ZoneColors,
    val project: ZoneColors,
    val service: ZoneColors,
    val food: ZoneColors,
    val firstAid: ZoneColors,
)

/** An area of the plan. */
public data class ZoneColors(val fill: Color, val line: Color)

/** The palette of the 40C3 style guide. */
internal object Palette {
    val Black = Color(0xFF031202)
    val White = Color(0xFFDFEED5)
    val Green = Color(0xFF75B54B)
    val Teal = Color(0xFF13AEA3)
    val Blue = Color(0xFF999FCD)
    val Violet = Color(0xFFB78FBF)
    val Pink = Color(0xFFEB5D9D)
    val Red = Color(0xFFEB6F83)
    val Orange = Color(0xFFF28931)
    val Yellow = Color(0xFFFAB93E)
    val Sage = Color(0xFF7EAE83)
    val Forest = Color(0xFF3B5831)
    val Taupe = Color(0xFFB69D93)
}

/** On light floors the zones are the style guide colours, mixed with the floor. The darker line keeps them apart. */
private fun lightZone(color: Color) = ZoneColors(fill = color.copy(alpha = 0.4f), line = lerp(color, Palette.Black, 0.35f))

/** On dark floors mixing would turn violet into grey, so every zone has its own dark tone. */
private fun darkZone(fill: Long, line: Color) = ZoneColors(fill = Color(fill), line = line)

internal val lightColors = CongressColors(
    me = Palette.Yellow,
    onMe = Palette.Black,
    line = Palette.Black,
    onBlack = Palette.White,
    map = MapColors(
        outside = Color(0xFFCFE0C3),
        outsideDot = Color(0xFFB9CFAB),
        floor = Color(0xFFFCFEFA),
        floorSide = Color(0xFFA9C397),
        assembly = Color(0xFFE9F3E1),
        assemblyLine = Color(0xFFC3D9B5),
        closed = Color(0xFFDBE8D1),
        closedHatch = Color(0xFFB9CFAB),
        wall = Color(0xFF0B2408),
        wallSide = Color(0xFF6F9A72),
        stairs = Color(0xFF558459),
        obstacle = Color(0xFFFFFFFF),
        obstacleSide = Color(0xFF8FB08A),
        label = Palette.Black,
        labelMuted = Palette.Forest,
        halo = Color(0xFFF6FBF2),
        help = lightZone(Palette.Red),
        hall = lightZone(Palette.Blue),
        bar = lightZone(Palette.Violet),
        sessions = lightZone(Palette.Sage),
        project = lightZone(Palette.Taupe),
        service = lightZone(Palette.Teal),
        food = lightZone(Palette.Orange),
        firstAid = lightZone(Palette.Pink),
    ),
)

internal val darkColors = CongressColors(
    me = Palette.Yellow,
    onMe = Palette.Black,
    line = Palette.Green,
    onBlack = Palette.White,
    map = MapColors(
        outside = Palette.Black,
        outsideDot = Color(0xFF143010),
        floor = Color(0xFF0F290C),
        floorSide = Color(0xFF07190A),
        assembly = Color(0xFF1A4214),
        assemblyLine = Color(0xFF2F6124),
        closed = Color(0xFF07190A),
        closedHatch = Color(0xFF1C3A17),
        wall = Color(0xFFA5E07A),
        wallSide = Color(0xFF33601F),
        stairs = Palette.Green,
        obstacle = Color(0xFF4A7A3A),
        obstacleSide = Color(0xFF142F10),
        label = Palette.White,
        labelMuted = Color(0xFFA5C795),
        halo = Palette.Black,
        help = darkZone(0xFF6B2F38, Palette.Red),
        hall = darkZone(0xFF3F4372, Palette.Blue),
        bar = darkZone(0xFF5C3D66, Palette.Violet),
        sessions = darkZone(0xFF2F4A34, Palette.Sage),
        project = darkZone(0xFF51423C, Palette.Taupe),
        service = darkZone(0xFF0B5650, Palette.Teal),
        food = darkZone(0xFF75400F, Palette.Orange),
        firstAid = darkZone(0xFF6E2748, Palette.Pink),
    ),
)

internal val lightScheme = schemeOf(
    background = Palette.White,
    raised = Color(0xFFF6FBF2),
    text = Palette.Black,
    muted = Palette.Forest,
    line = Palette.Black,
    divider = Color(0xFFABC09C),
    inverse = Palette.Black,
    onInverse = Palette.White,
)

internal val darkScheme = schemeOf(
    background = Palette.Black,
    raised = Color(0xFF0F290C),
    text = Palette.White,
    muted = Color(0xFFA5C795),
    line = Palette.Green,
    divider = Color(0xFF284A1B),
    inverse = Palette.Green,
    onInverse = Palette.Black,
)

/** Names every role, so that no default purple of Material slips in. */
private fun schemeOf(
    background: Color,
    raised: Color,
    text: Color,
    muted: Color,
    line: Color,
    divider: Color,
    inverse: Color,
    onInverse: Color,
) = ColorScheme(
    primary = inverse,
    onPrimary = onInverse,
    primaryContainer = Palette.Yellow,
    onPrimaryContainer = Palette.Black,
    inversePrimary = onInverse,
    secondary = muted,
    onSecondary = background,
    secondaryContainer = raised,
    onSecondaryContainer = text,
    tertiary = muted,
    onTertiary = background,
    tertiaryContainer = raised,
    onTertiaryContainer = text,
    background = background,
    onBackground = text,
    surface = background,
    onSurface = text,
    surfaceVariant = raised,
    onSurfaceVariant = muted,
    surfaceTint = background,
    inverseSurface = inverse,
    inverseOnSurface = onInverse,
    error = text,
    onError = background,
    errorContainer = raised,
    onErrorContainer = text,
    outline = line,
    outlineVariant = divider,
    scrim = Color.Black,
    surfaceBright = raised,
    surfaceDim = background,
    surfaceContainer = background,
    surfaceContainerHigh = raised,
    surfaceContainerHighest = raised,
    surfaceContainerLow = background,
    surfaceContainerLowest = background,
    primaryFixed = Palette.Yellow,
    primaryFixedDim = Palette.Yellow,
    onPrimaryFixed = Palette.Black,
    onPrimaryFixedVariant = Palette.Black,
    secondaryFixed = Palette.White,
    secondaryFixedDim = Palette.White,
    onSecondaryFixed = Palette.Black,
    onSecondaryFixedVariant = Palette.Forest,
    tertiaryFixed = Palette.White,
    tertiaryFixedDim = Palette.White,
    onTertiaryFixed = Palette.Black,
    onTertiaryFixedVariant = Palette.Forest,
)
