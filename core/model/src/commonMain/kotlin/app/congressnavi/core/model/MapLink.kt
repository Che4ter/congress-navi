package app.congressnavi.core.model

/** Where a link points to. */
public sealed interface LinkTarget {
    /** A place by its slug or its number. */
    public data class Slug(val value: String) : LinkTarget

    /** A spot on the plan. */
    public data class Spot(val point: MapPoint) : LinkTarget
}

/** What another app asks for. Nothing in here is trusted, see [parseMapLink]. */
public data class MapLink(
    val target: LinkTarget,
    val from: LinkTarget? = null,
    val stepFree: Boolean = false,
    /** When the event at the target starts, in seconds since 1970. */
    val startsAt: Long? = null,
)

/** The scheme for other apps, as in `congressnavi://to/uptime-bar`. */
public const val LINK_SCHEME: String = "congressnavi"

private const val WEB_HOST = "40c3.c3nav.de"
private const val MAX_LINK_LENGTH = 500
private const val MAX_SLUG_LENGTH = 100
private val SLUG = Regex("[a-zA-Z0-9_.:-]{1,$MAX_SLUG_LENGTH}")
private val WEB_LINK = Regex("https?://${Regex.escape(WEB_HOST)}/\\S+", RegexOption.IGNORE_CASE)
private const val LATEST_START = 4_102_444_800L // 2100, keeps clock arithmetic safe

/** The edges of the plan in c3nav coordinates. */
private val PLAN_X = 98.0..765.0
private val PLAN_Y = 126.0..440.0

/** Reads a c3nav link or a link of [LINK_SCHEME]. Returns null for everything that does not name a place. */
public fun parseMapLink(uri: String): MapLink? {
    if (uri.length > MAX_LINK_LENGTH) return null
    val scheme = uri.substringBefore("://", "").lowercase()
    val rest = uri.substringAfter("://", "")
    return when (scheme) {
        "http", "https" -> parseWebLink(rest)
        LINK_SCHEME -> parseOwnLink(rest)
        else -> null
    }
}

/** The first c3nav link in a shared [text]. */
public fun findMapLink(text: String): MapLink? =
    WEB_LINK.findAll(text.take(MAX_LINK_LENGTH * 10)).firstNotNullOfOrNull { parseMapLink(it.value.trimEnd('.', ',', ')', '!', '?')) }

/** The address of this place in c3nav, which also works for people without the app. */
public fun Place.webLink(): String = "https://$WEB_HOST/l/$slug/"

/** The address of this spot in c3nav, for sharing where somebody is. */
public fun MapPoint.webLink(): String = "https://$WEB_HOST/l/$slug/"

/** How c3nav names a spot without a place. */
public val MapPoint.slug: String get() = "c:${level.shortName.lowercase()}:${x.toPlan()}:${y.toPlan()}"

/** Reads a [slug] of a spot, or null for everything else. The result lies on the plan. */
public fun spotOf(slug: String): MapPoint? = (parseTarget(slug) as? LinkTarget.Spot)?.point

/** The address of this place in this app, as [parseMapLink] reads it. */
public fun Place.ownLink(stepFree: Boolean, startsAt: Long?): String =
    "$LINK_SCHEME://to/$slug?free=${if (stepFree) 1 else 0}" + startsAt?.let { "&start=$it" }.orEmpty()

/** Two digits after the point, written the same in every language. */
private fun Double.toPlan(): String = (kotlin.math.round(this * 100) / 100).toString()

private fun parseWebLink(rest: String): MapLink? {
    if (!rest.substringBefore('/').equals(WEB_HOST, ignoreCase = true)) return null
    val path = rest.substringAfter('/', "").substringBefore('?').substringBefore('#')
        .split('/')
        .filter { it.isNotEmpty() && !it.startsWith("@") }
        .let { if (it.firstOrNull() == "embed") it.drop(1) else it }
    return when (path.firstOrNull()) {
        "l", "o", "d" -> path.getOrNull(1)?.let(::parseTarget)?.let(::MapLink)
        "r" -> {
            val target = path.getOrNull(2)?.let(::parseTarget) ?: return null
            MapLink(target, from = parseTarget(path[1]))
        }
        else -> null
    }
}

private fun parseOwnLink(rest: String): MapLink? {
    val path = rest.substringBefore('?').split('/').filter(String::isNotEmpty)
    if (path.size != 2 || path[0] != "to") return null
    val target = parseTarget(path[1]) ?: return null
    val options = rest.substringAfter('?', "").split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    return MapLink(
        target = target,
        from = options["from"]?.let(::parseTarget),
        stepFree = options["free"] == "1",
        startsAt = options["start"]?.toLongOrNull()?.takeIf { it in 1..LATEST_START },
    )
}

private fun parseTarget(text: String): LinkTarget? {
    if (!SLUG.matches(text)) return null
    if (!text.startsWith("c:")) return LinkTarget.Slug(text)
    val parts = text.split(':')
    if (parts.size != 4) return null
    val level = Level.ofShortName(parts[1]) ?: return null
    val x = parts[2].toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null
    val y = parts[3].toDoubleOrNull()?.takeIf(Double::isFinite) ?: return null
    return LinkTarget.Spot(MapPoint(x.coerceIn(PLAN_X), y.coerceIn(PLAN_Y), level))
}
