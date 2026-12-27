package app.congressnavi

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

/** Lets the visitor choose who gets the signal log at [path]. */
internal fun Context.shareSignals(path: String) {
    val uri = FileProvider.getUriForFile(this, "$packageName.signals", File(path))
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    // This app takes texts too, but only those with a link in them.
    val chooser = Intent.createChooser(send, null)
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, MainActivity::class.java)))
    try {
        startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        // A phone without any app that takes files.
    }
}
