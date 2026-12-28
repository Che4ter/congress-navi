package app.congressnavi.core.model

/** Closed lines as `x0, y0, x1, y1, …` in metres. Rings inside other rings are holes. */
public typealias Rings = List<FloatArray>

/** The coloured areas and lines of a floor, in the order they are drawn. */
public enum class Zone(
    public val key: String,
    /** Full of tables and people, so nobody wants to walk through without a reason. */
    public val isCrowded: Boolean = false,
) {
    Inside("in"),
    Assemblies("asm", isCrowded = true),
    Help("help", isCrowded = true),
    Hall("hall", isCrowded = true),
    Bar("bar", isCrowded = true),
    Sessions("sos", isCrowded = true),
    Project("prj", isCrowded = true),
    Shop("shop", isCrowded = true),
    Food("food", isCrowded = true),
    FirstAid("aid"),
    Angel("angel"),
    Elevator("lift"),
    Wc("wc"),
    Closed("blk"),
    Stairs("stair"),
    Wall("wall"),
}

/** Tables, stages and counters of the same [height] in metres. */
public class Obstacles(public val height: Float, public val rings: Rings)

/** The drawing of one floor. */
public class FloorMap(public val zones: Map<Zone, Rings>, public val obstacles: List<Obstacles>)

/** Everything about the building that ships with the app and works without network. */
public class MapPack(
    /** The map version of c3nav this was built from. */
    public val version: String,
    public val floors: Map<Level, FloorMap>,
    public val grid: WalkGrid,
    public val links: List<FloorLink>,
    /** Doors that lead only out or only in. c3nav does not know them. */
    public val oneWays: List<OneWay>,
    /** Places c3nav could not reach when the pack was built. */
    public val closedPlaces: Set<Int>,
    /** Places with a way in this pack that c3nav does not know. Its no does not count for them. */
    public val openPlaces: Set<Int> = emptySet(),
)
