package app.congressnavi.core.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.congressnavi.core.model.PlaceCategory

/** The width of every frame. */
public val FrameWidth: Dp = 2.dp

/** The smallest size of anything one can tap. */
public val TouchSize: Dp = 48.dp

/** A filled box with the frame of the congress around it. */
@Composable
public fun Modifier.framed(
    color: Color = MaterialTheme.colorScheme.background,
    line: Color = CongressTheme.colors.line,
): Modifier = background(color).border(FrameWidth, line)

/** A square button with an icon. [active] fills it with the colour of the visitor. */
@Composable
public fun FramedIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    iconModifier: Modifier = Modifier,
) {
    val colors = CongressTheme.colors
    Box(
        modifier = modifier
            .size(TouchSize)
            .framed(if (active) colors.me else MaterialTheme.colorScheme.background, if (active) colors.onMe else colors.line)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = description,
            modifier = iconModifier.size(24.dp),
            tint = if (active) colors.onMe else MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** An icon button without a frame, for title bars. */
@Composable
public fun PlainIconButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(TouchSize).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, Modifier.size(24.dp))
    }
}

/** The one yellow button of a screen. */
@Composable
public fun MainButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    val colors = CongressTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .border(FrameWidth, colors.me)
            .padding(FrameWidth)
            .framed(colors.me, colors.onMe)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(28.dp), tint = colors.onMe)
        Text(text, color = colors.onMe, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    }
}

/** Any other button with a text. */
@Composable
public fun FramedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
) {
    Row(
        modifier = modifier
            .framed(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = TouchSize)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.size(22.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** The bar at the top of a sheet with a title and buttons at its end. */
@Composable
public fun TitleBar(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    onColor: Color = MaterialTheme.colorScheme.onPrimary,
    actions: @Composable () -> Unit = {},
) {
    CompositionLocalProvider(LocalContentColor provides onColor) {
        Row(modifier.fillMaxWidth().background(color), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 11.dp).semantics { heading() },
                style = if (title.length > 34) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
            )
            actions()
        }
    }
}

/** A coloured square with the icon of a kind of place. */
@Composable
public fun PlaceIcon(style: PlaceStyle, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    Box(
        modifier = modifier.size(size).background(style.color),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(style.icon), null, Modifier.size(size * 0.6f), tint = CongressTheme.colors.onMe)
    }
}

/** The line between two parts of a screen, as wide as a frame. */
@Composable
public fun FrameDivider(modifier: Modifier = Modifier): Unit =
    HorizontalDivider(modifier, FrameWidth, MaterialTheme.colorScheme.outline)

/** A text with a box to tick. The whole row reacts to a tap. */
@Composable
public fun CheckRow(text: String, isOn: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.toggleable(isOn, role = Role.Checkbox, onValueChange = onChange).defaultMinSize(minHeight = TouchSize),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(if (isOn) CongressIcons.CheckBox else CongressIcons.CheckBoxBlank), null)
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** The button of a category on the start screen. The [modifier] says what a tap does. */
@Composable
public fun CategoryTile(category: PlaceCategory, modifier: Modifier = Modifier) {
    val ink = CongressTheme.colors.onMe
    Column(
        modifier = modifier.defaultMinSize(minHeight = 84.dp).padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        Icon(painterResource(category.style.icon), null, Modifier.size(32.dp), tint = ink)
        Text(category.label(), color = ink, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
    }
}
