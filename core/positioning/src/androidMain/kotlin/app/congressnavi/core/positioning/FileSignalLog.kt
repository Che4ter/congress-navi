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
 * One JSON object per line in a file in [directory], which nothing else may use. It never goes on after the app was
 * closed. All calls come from the main thread, and [disk] may only do one thing at a time.
 */
public class FileSignalLog(
    private val directory: File,
    private val appVersion: String,
    private val scope: CoroutineScope,
    private val disk: CoroutineDispatcher,
) : SignalLog {
    private val stateFlow = MutableStateFlow(SignalLog.State())
    private val waiting = StringBuilder()

    init {
        scope.launch(disk) {
            val left = file?.length() ?: 0
            stateFlow.compareAndSet(SignalLog.State(), SignalLog.State(bytes = left))
        }
    }

    override val state: StateFlow<SignalLog.State> = stateFlow.asStateFlow()

    private val file: File? get() = directory.listFiles()?.firstOrNull()

    override fun start() {
        val name = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneId.systemDefault()).format(Instant.now())
        waiting.clear()
        scope.launch(disk) {
            directory.deleteRecursively()
            directory.mkdirs()
            File(directory, "congress-navi-signals-$name.txt").createNewFile()
        }
        stateFlow.value = SignalLog.State(isOn = true)
        write(
            "start",
            "app" to appVersion,
            "phone" to "${Build.MANUFACTURER} ${Build.MODEL}",
            "android" to Build.VERSION.SDK_INT,
            "at" to Instant.now().toString(),
        )
    }

    override fun stop() {
        if (!stateFlow.value.isOn) return
        write("stop")
        save()
        stateFlow.value = stateFlow.value.copy(isOn = false)
    }

    override suspend fun finish(): String? {
        stop()
        return withContext(disk) { file?.path }
    }

    override fun delete() {
        waiting.clear()
        stateFlow.value = SignalLog.State()
        scope.launch(disk) { directory.deleteRecursively() }
    }

    override fun write(kind: String, vararg values: Pair<String, Any?>) {
        if (!stateFlow.value.isOn) return
        val line = JSONObject().put("ms", SystemClock.elapsedRealtime()).put("kind", kind)
        for ((name, value) in values) line.put(name, value.toJson())
        waiting.append(line).append('\n')
        // The app may end at any time after the sensors went to sleep.
        if (waiting.length >= ENOUGH || kind == "sensors") save()
        if (stateFlow.value.bytes > MOST_BYTES) stateFlow.value = stateFlow.value.copy(isOn = false)
    }

    private fun save() {
        val text = waiting.toString()
        waiting.clear()
        stateFlow.value = stateFlow.value.run { copy(bytes = bytes + text.length) }
        scope.launch(disk) {
            try {
                file?.appendText(text)
            } catch (_: IOException) {
                // The phone is full. A log with a gap is still good for something.
            }
        }
    }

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

        /** Several hours. */
        const val MOST_BYTES = 10_000_000L
    }
}
