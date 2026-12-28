package app.congressnavi.core.data

import app.congressnavi.core.model.FloorLink
import app.congressnavi.core.model.FloorMap
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.LinkKind
import app.congressnavi.core.model.MapPack
import app.congressnavi.core.model.MapPoint
import app.congressnavi.core.model.Obstacles
import app.congressnavi.core.model.Rings
import app.congressnavi.core.model.OneWay
import app.congressnavi.core.model.WalkGrid
import app.congressnavi.core.model.Zone
import kotlinx.serialization.Serializable
import kotlin.io.encoding.Base64

/** Reads the map that ships with the app. `tools/map` builds the file. */
internal class MapPackLoader {
    private val dto by lazy { c3navJson.decodeFromString<MapPackDto>(readResource("$RESOURCES/map-pack.json")) }

    /** Rough floors such as «0-1», which are drawn as part of a real one, by the id of c3nav. */
    val levels: Map<Int, Level> by lazy { dto.levels.mapNotNull { level -> Level.ofId(level.base)?.let { level.id to it } }.toMap() }

    val pack: MapPack by lazy {
        val floors = dto.floors.entries.mapNotNull { (id, floor) -> Level.ofId(id)?.let { it to floor.toModel() } }.toMap()
        MapPack(
            version = dto.version,
            floors = floors,
            grid = dto.grid.toModel(
                steps = floors.mapValues { (_, floor) -> floor.zones[Zone.Stairs].orEmpty() },
                crowded = floors.mapValues { (_, floor) -> floor.zones.filterKeys(Zone::isCrowded).values.flatten() },
            ),
            links = dto.links.map {
                val kind = LinkKind.entries.first { kind -> kind.name.equals(it.kind, true) }
                FloorLink(kind, it.from.toPoint(), it.to.toPoint(), it.metres, isOneWay = it.oneWay || kind == LinkKind.Escalator)
            },
            oneWays = dto.oneWays.map { OneWay(it.from.toPoint(), it.to.toPoint()) },
            closedPlaces = dto.closed.toSet(),
            openPlaces = dto.open.toSet(),
        )
    }

    private fun List<Double>.toPoint() = MapPoint(this[0], this[1], checkNotNull(Level.ofId(this[2].toInt())) { "Unknown level in $this" })

    private fun GridDto.toModel(steps: Map<Level, Rings>, crowded: Map<Level, Rings>) = WalkGrid(
        width = width,
        height = height,
        left = left,
        top = top,
        cellSize = cell,
        walkable = cells.entries.mapNotNull { (id, packed) ->
            val bits = inflate(Base64.decode(packed))
            Level.ofId(id)?.let { it to BooleanArray(width * height) { i -> bits[i shr 3].toInt() shr (7 - (i and 7)) and 1 == 1 } }
        }.toMap(),
        steps = steps,
        crowded = crowded,
    )

    private fun FloorDto.toModel() = FloorMap(
        zones = zones.entries.mapNotNull { (key, rings) -> Zone.entries.firstOrNull { it.key == key }?.let { it to rings.toMetres() } }.toMap(),
        obstacles = obstacles.map { Obstacles(it.height, it.rings.toMetres()) }.sortedBy(Obstacles::height),
    )

    /** The file holds the first point and then the way to each next one, in twentieths of a metre. */
    private fun List<IntArray>.toMetres(): Rings = map { ring ->
        val sums = IntArray(2)
        FloatArray(ring.size) { i ->
            sums[i % 2] += ring[i]
            sums[i % 2] / UNITS_PER_METRE
        }
    }

    private companion object {
        const val UNITS_PER_METRE = 20f
    }
}

@Serializable
private class MapPackDto(
    val version: String,
    val levels: List<LevelDto>,
    val grid: GridDto,
    val links: List<LinkDto>,
    val oneWays: List<OneWayDto> = emptyList(),
    val closed: List<Int>,
    val open: List<Int> = emptyList(),
    val floors: Map<Int, FloorDto>,
)

@Serializable
private class LevelDto(val id: Int, val base: Int)

@Serializable
private class GridDto(val width: Int, val height: Int, val left: Double, val top: Double, val cell: Double, val cells: Map<Int, String>)

@Serializable
private class LinkDto(val kind: String, val from: List<Double>, val to: List<Double>, val metres: Double, val oneWay: Boolean = false)

@Serializable
private class OneWayDto(val from: List<Double>, val to: List<Double>)

@Serializable
private class FloorDto(val zones: Map<String, List<IntArray>>, val obstacles: List<ObstacleDto>)

@Serializable
private class ObstacleDto(val height: Float, val rings: List<IntArray>)
