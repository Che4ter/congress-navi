package app.congressnavi.core.model

/** A text in both app languages. c3nav often has only one of them. */
public data class LocalizedText(val de: String, val en: String) {
    /** The text for a language tag such as `de` or `de-CH`. Everything but German reads English. */
    public fun of(languageTag: String): String = if (languageTag.startsWith("de", ignoreCase = true)) de else en
}

/** What a place is, as far as the app treats places differently. */
public enum class PlaceKind {
    Building,
    Stage,
    Bar,
    Food,
    FirstAid,
    Sessions,
    Help,
    Wc,
    AccessibleWc,
    Habitat,
    Shop,
    Elevator,
    Smoking,
    Project,
    Assembly,
    Gate,
    Room,
    Other,
}

/** Something at the congress one can walk to. */
public data class Place(
    val id: Int,
    val slug: String,
    val name: LocalizedText,
    /** What it is and where, as c3nav words it, without floor and grid square. */
    val area: LocalizedText,
    val kind: PlaceKind,
    val point: MapPoint,
    val gridSquare: String? = null,
    val searchTerms: String = "",
    /** The [name] belongs to the place next to it, because this one has none. */
    val isUnnamed: Boolean = false,
    /** It fills a hall, so its name belongs on the map even from far away. */
    val fillsHall: Boolean = false,
)

/** Groups of places for the buttons on the start screen. The [key] is what settings store. */
public enum class PlaceCategory(
    public val key: String,
    public val kinds: Set<PlaceKind>,
    /** Any of these places will do, so one tap leads to the closest. Otherwise the visitor picks from a list. */
    public val interchangeable: Boolean,
) {
    Wc("wc", setOf(PlaceKind.Wc, PlaceKind.AccessibleWc), true),
    Food("food", setOf(PlaceKind.Food), true),
    Bar("bar", setOf(PlaceKind.Bar), true),
    Halls("halls", setOf(PlaceKind.Stage), false),
    Sessions("sessions", setOf(PlaceKind.Sessions), false),
    AccessibleWc("accessible-wc", setOf(PlaceKind.AccessibleWc), true),
    FirstAid("first-aid", setOf(PlaceKind.FirstAid), true),
    Help("help", setOf(PlaceKind.Help), false),
    Elevator("elevator", setOf(PlaceKind.Elevator), true),
    Smoking("smoking", setOf(PlaceKind.Smoking), true),
    Shop("shop", setOf(PlaceKind.Shop), false),
    ;

    public companion object {
        /** The buttons of a new installation. */
        public val defaultQuick: List<PlaceCategory> = listOf(Wc, Food, Bar, Halls)

        /** Four different categories from stored [keys]. Unknown, repeated and missing ones are filled with defaults. */
        public fun quickFrom(keys: List<String>): List<PlaceCategory> =
            (keys.mapNotNull { key -> entries.firstOrNull { it.key == key } } + defaultQuick + entries)
                .distinct()
                .take(defaultQuick.size)
    }
}
