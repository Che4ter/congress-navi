package app.congressnavi

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Tells Taktfahrplan where the visitor was last, as one row under `content://app.congressnavi.position/current`. The
 * manifest lets nobody else in. Without a recent position there is no row. Asking never starts a sensor.
 */
class PositionProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor? {
        if (uri.path != "/current") return null
        val cursor = MatrixCursor(projection?.filter { it in COLUMNS }?.toTypedArray() ?: COLUMNS)
        val values = runBlocking { current() } ?: return cursor
        val row = cursor.newRow()
        cursor.columnNames.forEach { row.add(it, values[it]) }
        return cursor
    }

    private suspend fun current(): Map<String, Any>? {
        val container = (context?.applicationContext as AppContainerOwner).container
        // A process that just started for this question knows no position, so it need not read the settings.
        if (container.positioning.position.value == null) return null
        val settings = container.data.settings.settings.first()
        val known = withContext(Dispatchers.Main.immediate) { container.positioning.lastKnown(followsSteps = !settings.onWheels) } ?: return null
        val point = known.position.point
        return mapOf(
            LEVEL to point.level.shortName.lowercase(),
            X to point.x,
            Y to point.y,
            ACCURACY to known.position.accuracy,
            MEASURED_AT to (container.clock.now() - known.age).toEpochMilliseconds(),
            SOURCE to when {
                known.bySteps -> "steps"
                known.byWifi -> "wifi"
                else -> "hand"
            },
            SPEED to settings.walkingSpeed,
        )
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.app.congressnavi.position"

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0

    private companion object {
        const val LEVEL = "level"
        const val X = "x"
        const val Y = "y"
        const val ACCURACY = "accuracy_m"
        const val MEASURED_AT = "measured_at"
        const val SOURCE = "source"
        const val SPEED = "speed_mps"
        val COLUMNS = arrayOf(LEVEL, X, Y, ACCURACY, MEASURED_AT, SOURCE, SPEED)
    }
}
