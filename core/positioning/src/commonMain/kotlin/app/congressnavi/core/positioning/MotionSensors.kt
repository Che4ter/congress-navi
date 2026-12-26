package app.congressnavi.core.positioning

/** The sensors of the phone, reduced to what the app needs. All times are in milliseconds since some fixed moment. */
public interface MotionSensors {
    /** Reports every measurement to [onMeasurement] until [stop]. Returns false if nobody counts steps. */
    public fun start(onMeasurement: (Measurement) -> Unit): Boolean

    /** Ends all reports. */
    public fun stop()

    /** The current time on the same clock as the measurements. */
    public fun now(): Long
}

/** One value of a sensor. */
public sealed interface Measurement {
    /** One step. */
    public data object Step : Measurement

    /** Where the phone points against an unknown but steady reference, in degrees clockwise. Nothing magnetic disturbs it. */
    public data class Turn(val degrees: Double) : Measurement

    /**
     * Where the phone points against true north, in degrees clockwise, with the strength of the magnetic field and what
     * it should be at the venue in microtesla. Steel and power cables show in the strength.
     */
    public data class Compass(val degrees: Double, val field: Double, val expectedField: Double) : Measurement

    /** Air pressure in hectopascal. */
    public data class Pressure(val hectopascal: Double) : Measurement
}
