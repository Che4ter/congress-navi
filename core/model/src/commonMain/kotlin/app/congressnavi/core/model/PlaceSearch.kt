package app.congressnavi.core.model

/** Finds [places] by their words, fast enough for every letter that somebody types. */
public class PlaceIndex(places: List<Place>) {
    private class Entry(val place: Place) {
        val name = place.name.de.searchWords() + place.name.en.searchWords()
        val area = place.area.de.searchWords() + place.area.en.searchWords()
        val meaning = area + place.searchTerms.searchWords()
        val rest = meaning + place.slug.searchWords() + place.gridSquare.orEmpty().searchWords()

        fun rank(words: List<String>): Int? {
            // «B2» is the hall first, and only then everything in it.
            if (place.kind == PlaceKind.Building && name.containsAll(words)) return -1
            return words.maxOf { word ->
                when {
                    word in name && word in area -> 0
                    word in name -> 1
                    word in meaning -> 2
                    name.any { it.startsWith(word) } -> 3
                    rest.any { it.startsWith(word) } -> 4
                    name.any { word in it } -> 5
                    else -> return null
                }
            }
        }
    }

    private class Match(val place: Place, val rank: Int, val metres: Double)

    private val entries = places.map(::Entry)

    /**
     * The places that match every word of [query], best first. A bar with «bar» in its name comes before other places
     * called so, then come places that are one, beginnings of words and everything else. Equal matches are sorted by
     * [metres].
     */
    public fun search(query: String, metres: (Place) -> Double?): List<Place> {
        val words = query.searchWords()
        if (words.isEmpty()) return emptyList()
        return entries
            .mapNotNull { entry -> entry.rank(words)?.let { Match(entry.place, it, metres(entry.place) ?: Double.MAX_VALUE) } }
            .sortedWith(compareBy({ it.rank }, { it.metres }, { it.place.name.de }))
            .map { it.place }
    }
}

private fun String.searchWords(): List<String> =
    lowercase().map { FOLDED[it] ?: it }.joinToString("").split(SEPARATORS).filter(String::isNotEmpty)

private val SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

/** Letters that many people type without their marks, or not at all because their keyboard has none. */
private val FOLDED = buildMap {
    for ((plain, marked) in listOf(
        'a' to "äàáâãåăąæ", 'c' to "çćč", 'e' to "éèêëęě", 'i' to "íìîï", 'l' to "ł", 'n' to "ñńň",
        'o' to "öóòôõőø", 's' to "śšșş", 't' to "țţť", 'u' to "üúùûűů", 'y' to "ýÿ", 'z' to "źżž",
    )) {
        marked.forEach { put(it, plain) }
    }
}
