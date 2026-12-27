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

/** Whether the schedule of the congress has events here. */
internal val Place.hasProgram: Boolean get() = kind == PlaceKind.Stage || kind == PlaceKind.Sessions || slug in WITH_PROGRAM

/** Most assemblies have no events. These had at least five in the schedule of 27 December 2026. */
private val WITH_PROGRAM = setOf(
    "audio-area", "bitsundbaeume-aboutfreedom", "c3kidspace", "c3lounge", "cannabis-assembly", "cbase", "cdc", "cryptochurch",
    "fossasia", "hackertours", "haecksen", "hardwarehackingarea", "hot-ws", "kinkygeeks", "klimatheaux", "komona", "lisp", "naplab",
    "prag", "rdf", "sendezentrum", "sendezentrum-stage", "shanghai", "sons-quantum-computing", "sos-a1-a", "sos-a1-b",
    "st-petersburg", "teckids", "textilehacking", "uact", "wikipaka-workshop", "workshop-bits-baume",
)

/** Opens the events at [place] in Taktfahrplan. Returns false if that app is missing, or too old for the link. */
internal fun Context.openProgram(place: Place): Boolean = open(
    Intent(Intent.ACTION_VIEW, Uri.Builder().scheme("taktfahrplan").authority("room").appendPath(place.slug).build()).setPackage("app.taktfahrplan"),
)

/** Opens [link] in the browser, even if this app opens such links itself. */
internal fun Context.openInBrowser(link: String): Boolean =
    open(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(link.toUri()))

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
