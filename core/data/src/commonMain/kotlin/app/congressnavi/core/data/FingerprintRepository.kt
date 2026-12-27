package app.congressnavi.core.data

import app.congressnavi.core.model.AccessPoint
import app.congressnavi.core.model.Fingerprint
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Position
import app.congressnavi.core.model.Signal
import app.congressnavi.core.model.learn
import app.congressnavi.core.model.recognise
import app.congressnavi.core.model.signals
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.FileSystem
import okio.IOException
import okio.Path

/**
 * An experiment. Remembers which access points the phone hears where the visitor said that they are, and recognises
 * these places later. It says where the visitor was, so nothing of it ever leaves the phone, and it has no times.
 */
public interface FingerprintRepository {
    /** How many places are known. */
    public val count: Flow<Int>

    /** The visitor gave the [position] while the phone heard the [accessPoints]. */
    public suspend fun learn(position: Position, accessPoints: List<AccessPoint>)

    /**
     * Wi-Fi and the steps agree on the [position] while the phone heard the [accessPoints]. Nothing learns from it so
     * far. While the signal log is on, it tries out how well that would work.
     */
    public suspend fun confirm(position: Position, accessPoints: List<AccessPoint>) {}

    /** Null if nothing known sounds like this. */
    public suspend fun recognise(accessPoints: List<AccessPoint>): Position?

    public suspend fun forget()
}

internal class FileFingerprintRepository(private val files: FileSystem, private val file: Path, private val io: CoroutineDispatcher) : FingerprintRepository {
    private val lock = Mutex()

    /** Null until the file is read. */
    private val known = MutableStateFlow<List<Fingerprint>?>(null)

    override val count: Flow<Int> = known.filterNotNull().map { it.size }.onStart { lock.withLock { load() } }

    override suspend fun learn(position: Position, accessPoints: List<AccessPoint>) = lock.withLock {
        val next = load().learn(Fingerprint(position, accessPoints.signals()))
        known.value = next
        withContext(io) { store(next) }
    }

    override suspend fun recognise(accessPoints: List<AccessPoint>): Position? = lock.withLock { load() }.recognise(accessPoints.signals())

    override suspend fun forget() = lock.withLock {
        known.value = emptyList()
        withContext(io) {
            try {
                files.delete(file)
            } catch (_: IOException) {
                // An empty file knows nothing either.
                store(emptyList())
            }
        }
    }

    private suspend fun load(): List<Fingerprint> = known.value ?: withContext(io) { read() }.also { known.value = it }

    private fun read(): List<Fingerprint> = try {
        c3navJson.decodeFromString<List<FingerprintDto>>(files.read(file) { readUtf8() }).mapNotNull { it.toFingerprint() }
    } catch (_: IOException) {
        emptyList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    /** Writes next to the file first, so that a crash never leaves half a file. */
    private fun store(prints: List<Fingerprint>) {
        val partial = file.parent!! / "${file.name}.part"
        try {
            files.createDirectories(file.parent!!)
            files.write(partial) { writeUtf8(c3navJson.encodeToString(prints.map(::FingerprintDto))) }
            files.atomicMove(partial, file)
        } catch (_: IOException) {
            // Then it only counts until the app ends.
        }
    }
}

@Serializable
internal class FingerprintDto(val x: Double, val y: Double, val level: Int, val accuracy: Double, val signals: Map<String, SignalDto>) {
    constructor(from: Fingerprint) : this(
        x = from.position.point.x,
        y = from.position.point.y,
        level = from.position.point.level.id,
        accuracy = from.position.accuracy,
        signals = from.signals.mapValues { (_, signal) -> SignalDto(signal.rssi, signal.distance) },
    )

    fun toFingerprint(): Fingerprint? = Level.ofId(level)?.let { level ->
        Fingerprint(Position(MapPoint(x, y, level), accuracy), signals.mapValues { (_, signal) -> Signal(signal.rssi, signal.distance) })
    }
}

@Serializable
internal class SignalDto(val rssi: Int, val distance: Double? = null)
