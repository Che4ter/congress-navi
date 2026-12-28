package app.congressnavi.core.positioning

import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.round
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * One JSON object per line in a file in [directory], which nothing else may use. A second, empty file is there as long
 * as the log is on, so that it goes on after the app was closed. All calls come from the main thread, and [disk] may
 * only do one thing at a time.
 */
public class FileSignalLog(
    private val directory: File,
    private val appVersion: String,
    private val scope: CoroutineScope,
    private val disk: CoroutineDispatcher,
) : SignalLog {
    private val stateFlow = MutableStateFlow(SignalLog.State())
    private val waiting = StringBuilder()
    private val marker = File(directory, "on")

    init {
        scope.launch(disk) {
            val goesOn = marker.exists()
            if (goesOn) append(line("resume", "app" to appVersion, "at" to Instant.now().toString()))
            stateFlow.compareAndSet(SignalLog.State(), SignalLog.State(goesOn, file?.length() ?: 0))
        }
    }

    override val state: StateFlow<SignalLog.State> = stateFlow.asStateFlow()

    private val file: File? get() = directory.listFiles()?.firstOrNull { it != marker }

    override fun start() {
        waiting.clear()
        scope.launch(disk) { directory.deleteRecursively() }
        stateFlow.value = SignalLog.State(isOn = true)
        write(
            "start",
            "app" to appVersion,
            "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android" to Build.VERSION.SDK_INT,
            "at" to Instant.now().toString(),
        )
        flush()
    }

    override fun stop() {
        if (!stateFlow.value.isOn) return
        write("stop")
        flush()
        scope.launch(disk) { marker.delete() }
        stateFlow.value = stateFlow.value.copy(isOn = false)
    }

    override suspend fun save(): String? {
        flush()
        return withContext(disk) { file?.named()?.path }
    }

    override fun delete() {
        waiting.clear()
        stateFlow.value = SignalLog.State()
        scope.launch(disk) { directory.deleteRecursively() }
    }

    override fun write(kind: String, vararg values: Pair<String, Any?>) {
        if (!stateFlow.value.isOn) return
        waiting.append(line(kind, *values))
        // The app may end at any time after the sensors went to sleep.
        if (waiting.length >= ENOUGH || kind == "sensors") flush()
    }

    private fun line(kind: String, vararg values: Pair<String, Any?>): String {
        val line = JSONObject().put("ms", SystemClock.elapsedRealtime()).put("kind", kind)
        for ((name, value) in values) line.put(name, value.toJson())
        return "$line\n"
    }

    private fun flush() {
        if (waiting.isEmpty()) return
        val text = waiting.toString()
        waiting.clear()
        stateFlow.value = stateFlow.value.run { copy(bytes = bytes + text.length) }
        scope.launch(disk) { append(text) }
    }

    /** Only on [disk]. Android may have cleared the cache since the last time. */
    private fun append(text: String) {
        try {
            directory.mkdirs()
            marker.createNewFile()
            (file ?: File(directory, name())).appendText(text)
        } catch (_: IOException) {
            // The phone is full. A log with a gap is still good for something.
        }
    }

    /** A log goes on for days, so each copy gets the time when it was shared. */
    private fun File.named(): File = File(directory, name()).takeIf { it == this || renameTo(it) } ?: this

    /** The time comes first, so that a list of files shows it even if it cuts off the rest. */
    private fun name(): String =
        DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneId.systemDefault()).format(Instant.now()) + "-congress-navi-signals.txt"

    private fun Any?.toJson(): Any = when (this) {
        null -> JSONObject.NULL
        is Double -> if (isFinite()) round(this * 1000) / 1000 else JSONObject.NULL
        is List<*> -> JSONArray(map { it.toJson() })
        is Map<*, *> -> JSONObject().also { json -> for ((name, value) in this) json.put(name.toString(), value.toJson()) }
        else -> this
    }

    private companion object {
        /** In characters. A few seconds on the way. */
        const val ENOUGH = 8_000
    }
}
