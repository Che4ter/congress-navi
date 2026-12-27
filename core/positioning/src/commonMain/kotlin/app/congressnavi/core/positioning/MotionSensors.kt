package app.congressnavi.core.positioning

/** The sensors of the phone, reduced to what the app needs. All times are in milliseconds since some fixed moment. */
public interface MotionSensors {
    /** Reports every measurement to [onMeasurement] until [stop]. Returns false if nobody counts steps. */
    public fun start(onMeasurement: (Measurement) -> Unit): Boolean

    /** Ends all reports. */
    public fun stop()

    /** The current time on the same clock as the measurements. */
    public fun now(): Long

    /** What the phone has and how much each sensor reported since the last start, to find out why something is missing. */
    public val parts: List<Part> get() = emptyList()

    /** True if the phone should have a compass, but it said nothing since the start. A restart of the phone may wake it up. */
    public val isCompassSilent: Boolean get() = false

    /** The [name] is from the phone, null if it does not have this sensor. */
    public class Part(public val kind: String, public val name: String?, public val isRunning: Boolean) {
        public var reports: Int = 0
    }
}

/** One value of a sensor. */
public sealed interface Measurement {
    /** When it was measured. Some sensors report steps up to two seconds later. */
    public val at: Long

    /** One step. */
    public data class Step(override val at: Long) : Measurement

    /** How the phone is turned against an unknown but steady reference. Nothing magnetic disturbs it. */
    public data class Turn(override val at: Long, val attitude: Attitude) : Measurement

    /**
     * Where the phone points against true north, in degrees clockwise. Steel and power cables show in the strength of
     * the magnetic field, in microtesla, and in how steeply it goes into the ground.
     */
    public data class Compass(
        override val at: Long,
        val degrees: Double,
        val field: Double,
        val expectedField: Double,
        /** How many degrees the field is steeper or flatter than usual. */
        val dipError: Double = 0.0,
        /** How far off the phone itself expects to be, in degrees. Null if it does not tell. */
        val error: Double? = null,
        /** False if the phone says that its compass needs a calibration. */
        val isCalibrated: Boolean = true,
    ) : Measurement

    /** Air pressure in hectopascal. */
    public data class Pressure(override val at: Long, val hectopascal: Double) : Measurement
}
