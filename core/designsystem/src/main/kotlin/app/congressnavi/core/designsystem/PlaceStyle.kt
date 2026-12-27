package app.congressnavi.core.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.congressnavi.core.model.PlaceCategory
import app.congressnavi.core.model.PlaceKind

/** Icon and colour of a kind of place. The icon on it is always black. */
public data class PlaceStyle(@DrawableRes val icon: Int, val color: Color)

/** How this kind of place looks on the map, in lists and on buttons. */
public val PlaceKind.style: PlaceStyle
    get() = when (this) {
        PlaceKind.Building -> PlaceStyle(CongressIcons.Door, Palette.White)
        PlaceKind.Stage -> PlaceStyle(CongressIcons.Mic, Palette.Blue)
        PlaceKind.Bar -> PlaceStyle(CongressIcons.LocalBar, Palette.Violet)
        PlaceKind.Food -> PlaceStyle(CongressIcons.Restaurant, Palette.Orange)
        PlaceKind.FirstAid -> PlaceStyle(CongressIcons.Medical, Palette.Pink)
        PlaceKind.Sessions -> PlaceStyle(CongressIcons.Sessions, Palette.Sage)
        PlaceKind.Help -> PlaceStyle(CongressIcons.Info, Palette.Red)
        PlaceKind.Wc -> PlaceStyle(CongressIcons.Wc, Palette.Teal)
        PlaceKind.AccessibleWc -> PlaceStyle(CongressIcons.Accessible, Palette.Teal)
        PlaceKind.Habitat -> PlaceStyle(CongressIcons.Habitat, Palette.Green)
        PlaceKind.Shop -> PlaceStyle(CongressIcons.Store, Palette.Teal)
        PlaceKind.Elevator -> PlaceStyle(CongressIcons.Elevator, Palette.Teal)
        PlaceKind.Smoking -> PlaceStyle(CongressIcons.Smoking, Palette.White)
        PlaceKind.Project -> PlaceStyle(CongressIcons.Category, Palette.Taupe)
        PlaceKind.Assembly -> PlaceStyle(CongressIcons.Groups, Palette.Green)
        PlaceKind.Gate -> PlaceStyle(CongressIcons.Door, Palette.White)
        PlaceKind.Room -> PlaceStyle(CongressIcons.Door, Palette.White)
        PlaceKind.Other -> PlaceStyle(CongressIcons.Place, Palette.White)
    }

/** How the button of this category looks. */
public val PlaceCategory.style: PlaceStyle
    get() = when (this) {
        PlaceCategory.Wc -> PlaceKind.Wc
        PlaceCategory.Food -> PlaceKind.Food
        PlaceCategory.Bar -> PlaceKind.Bar
        PlaceCategory.Halls -> PlaceKind.Stage
        PlaceCategory.Sessions -> PlaceKind.Sessions
        PlaceCategory.AccessibleWc -> PlaceKind.AccessibleWc
        PlaceCategory.FirstAid -> PlaceKind.FirstAid
        PlaceCategory.Help -> PlaceKind.Help
        PlaceCategory.Elevator -> PlaceKind.Elevator
        PlaceCategory.Smoking -> PlaceKind.Smoking
        PlaceCategory.Shop -> PlaceKind.Shop
    }.style

/** The name of this category, short enough for a button. */
@Composable
@ReadOnlyComposable
public fun PlaceCategory.label(): String = stringResource(
    when (this) {
        PlaceCategory.Wc -> R.string.category_wc
        PlaceCategory.Food -> R.string.category_food
        PlaceCategory.Bar -> R.string.category_bar
        PlaceCategory.Halls -> R.string.category_halls
        PlaceCategory.Sessions -> R.string.category_sessions
        PlaceCategory.AccessibleWc -> R.string.category_accessible_wc
        PlaceCategory.FirstAid -> R.string.category_first_aid
        PlaceCategory.Help -> R.string.category_help
        PlaceCategory.Elevator -> R.string.category_elevator
        PlaceCategory.Smoking -> R.string.category_smoking
        PlaceCategory.Shop -> R.string.category_shop
    },
)
