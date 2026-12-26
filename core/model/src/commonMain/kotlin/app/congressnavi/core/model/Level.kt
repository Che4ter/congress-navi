package app.congressnavi.core.model

/** The floors of the building from bottom to top, with the id that c3nav gives them. */
public enum class Level(
    public val id: Int,
    /** The name of the floor in c3nav coordinates such as `c:0:120.5:300.1`. */
    public val shortName: String,
) {
    Ground(2, "0"),
    Mezzanine(213, "Z"),
    First(214, "1"),
    Second(215, "2"),
    Third(216, "3"),
    ;

    public companion object {
        /** The floor with this c3nav [id], or null if the app does not know it. */
        public fun ofId(id: Int): Level? = entries.firstOrNull { it.id == id }

        /** The floor with this name in c3nav coordinates, ignoring case, or null. */
        public fun ofShortName(name: String): Level? = entries.firstOrNull { it.shortName.equals(name, ignoreCase = true) }
    }
}
