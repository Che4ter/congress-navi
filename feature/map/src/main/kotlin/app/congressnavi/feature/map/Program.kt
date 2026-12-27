package app.congressnavi.feature.map

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind

/** Whether the schedule of the congress has events here. An assembly may have some too, but most have none. */
internal val Place.hasProgram: Boolean get() = kind == PlaceKind.Stage || kind == PlaceKind.Sessions

/** Opens the events at [place] in Taktfahrplan. Returns false if that app is missing, or too old for the link. */
internal fun Context.openProgram(place: Place): Boolean = open(
    Intent(Intent.ACTION_VIEW, Uri.Builder().scheme("taktfahrplan").authority("room").appendPath(place.slug).build()).setPackage("app.taktfahrplan"),
)

/** Says which app has the schedule, and where it is. */
@Composable
internal fun ProgramDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    QuestionDialog(
        title = stringResource(R.string.program_missing_title),
        text = stringResource(R.string.program_missing_text),
        yes = stringResource(R.string.program_missing_yes),
        no = stringResource(R.string.close),
    ) { isWanted ->
        onClose()
        if (isWanted) context.open(Intent(Intent.ACTION_VIEW, "https://github.com/Che4ter/taktfahrplan/releases/latest".toUri()))
    }
}

private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}
