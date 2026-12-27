package app.congressnavi.feature.map.plan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import app.congressnavi.core.model.Level
import app.congressnavi.core.model.Place
import app.congressnavi.core.model.PlaceKind
import app.congressnavi.core.testing.TestBuilding.place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanTest {
    private val camera = MapCamera(x = 200.0, y = 300.0, scale = 4.0, up = 30.0)

    @Test
    fun project_unproject_returnsSamePoint() {
        val point = camera.unproject(camera.project(231.5, 287.25))
        assertEquals(231.5, point.x, 1e-4)
        assertEquals(287.25, point.y, 1e-4)
    }

    @Test
    fun project_directionUp_pointsToTheTop() {
        // 30 degrees clockwise from the top of the plan, 10 metres away.
        val at = camera.project(200 + 5.0, 300 + 8.660254)
        assertEquals(0f, at.x, 0.01f)
        assertEquals(-40f, at.y, 0.01f)
    }

    private val free = Rect(0f, 200f, 1000f, 1600f)

    @Test
    fun targetMark_visibleTarget_isNotNeeded() {
        assertNull(targetMark(Offset(900f, 300f), free.center, free, emptyList(), side = 60f))
    }

    @Test
    fun targetMark_targetFarToTheRight_isAtTheRightEdge() {
        val mark = checkNotNull(targetMark(Offset(5000f, 900f), free.center, free, emptyList(), side = 60f))
        assertTrue("$mark", mark.right in 980f..1000f && mark.center.y == 900f)
    }

    /** The buttons at the side are more important, so the mark stays next to them. */
    @Test
    fun targetMark_buttonInTheWay_staysNextToIt() {
        val button = Rect(850f, 800f, 1000f, 1000f)
        val mark = checkNotNull(targetMark(Offset(5000f, 900f), free.center, free, listOf(button), side = 60f))
        assertTrue("$mark", mark.right in 830f..850f)
    }

    private val drawn = PlanView(camera, Size(1080f, 2400f))

    private fun needAfter(change: MapCamera.() -> MapCamera) = needOf(drawn, drawn.copy(camera = camera.change()))

    /** Drawing takes most of the battery that the map needs, so a few steps have to do with the same picture. */
    @Test
    fun need_fewSteps_isNothing() {
        assertEquals(Need.Nothing, needAfter { this })
        assertEquals(Need.Nothing, needAfter { panned(Offset(0f, 60f)) })
        assertEquals(Need.Nothing, needAfter { copy(up = 32.0) })
    }

    @Test
    fun need_pictureNearlyUsedUp_isSoon() {
        assertEquals(Need.Soon, needAfter { panned(Offset(100f, 0f)) })
        assertEquals(Need.Soon, needAfter { copy(up = 36.0) })
        assertEquals(Need.Soon, needAfter { copy(scale = scale * 1.3) })
    }

    @Test
    fun need_edgeOnTheScreen_isNow() {
        assertEquals(Need.Now, needAfter { panned(Offset(200f, 0f)) })
        assertEquals(Need.Now, needAfter { copy(scale = scale * 0.7) })
        assertEquals(Need.Now, needOf(drawn, drawn.copy(screen = Size(2400f, 1080f))))
    }

    @Test
    fun changed_zoomAndTurn_keepsTheSpotUnderTheFinger() {
        val finger = Offset(120f, -80f)
        val before = camera.unproject(finger)
        val after = camera.changed(scale = 9.0, up = 350.0, around = finger).unproject(finger)
        assertEquals(before.x, after.x, 1e-6)
        assertEquals(before.y, after.y, 1e-6)
    }

    @Test
    fun towards_acrossTheTop_takesTheShortWay() =
        assertEquals(0.0, camera.copy(up = 350.0).towards(camera.copy(up = 10.0), 0.5).up % 360, 1e-6)

    private val crowd = List(200) { place(it + 1, "Place $it", PlaceKind.Assembly, 100.0 + it % 20 * 2, 400.0 + it / 20 * 2) } +
        place(300, "Bar", PlaceKind.Bar, 120.0, 410.0) + place(301, "Upstairs", PlaceKind.Bar, 122.0, 412.0, Level.First)

    private fun labels(rules: LabelRules, zoom: Double = 10.0, covered: List<Rect> = emptyList(), before: Set<Int> = emptySet(), places: List<Place> = crowd, me: Rect? = null) = placeLabels(
        places = places,
        rules = rules,
        zoom = zoom,
        screen = Size(1000f, 1000f),
        covered = covered,
        me = me,
        aside = (20 * zoom).toFloat(),
        before = before,
        sizes = { _, style -> if (style == LabelStyle.Text) Size(60f, 20f) else Size(60f, 50f) },
        project = { Offset(((it.point.x - 100) * zoom).toFloat(), ((it.point.y - 400) * zoom).toFloat()) },
    )

    @Test
    fun placeLabels_crowdedHall_neverOverlap() {
        val covered = Rect(0f, 0f, 200f, 50f)
        val labels = labels(LabelRules(Level.Ground, allNames = true), covered = listOf(covered))
        assertTrue(labels.size > 10)
        for ((i, a) in labels.withIndex()) {
            assertTrue(!a.box.overlaps(covered))
            for (b in labels.drop(i + 1)) assertTrue("${a.place.slug} covers ${b.place.slug}", !a.box.overlaps(b.box))
        }
        assertTrue(labels.any { it.place.id == 300 })
        assertTrue(labels.none { it.place.id == 301 })
    }

    @Test
    fun placeLabels_namesOn_showsAssembliesEarlier() {
        assertTrue(labels(LabelRules(Level.Ground), zoom = 5.0).none { it.place.kind == PlaceKind.Assembly })
        assertTrue(labels(LabelRules(Level.Ground, allNames = true), zoom = 5.0).any { it.place.kind == PlaceKind.Assembly })
    }

    /** With a whole hall on the screen there is only space for a few of its names, and nobody knows which. */
    @Test
    fun placeLabels_wholeHall_hasNoAssemblies() {
        assertTrue(labels(LabelRules(Level.Ground, allNames = true), zoom = 3.0).none { it.place.kind == PlaceKind.Assembly })
    }

    /** Somebody in the middle of a hall still wants to read which one it is. */
    @Test
    fun placeLabels_visitorInTheMiddleOfAStage_nameMovesAside() {
        val stage = place(1, "Stage", PlaceKind.Stage, 140.0, 440.0)
        val bar = place(2, "Bar", PlaceKind.Bar, 180.0, 440.0)
        val at = Offset(400f, 400f)
        val me = Rect(at + Offset(-20f, 0f), 26f)
        val label = labels(LabelRules(Level.Ground), places = listOf(stage), me = me).single()
        assertTrue(!label.box.overlaps(me))
        assertTrue((label.box.center - at).getDistance() < 60)
        assertEquals(LabelStyle.Text, label.style)
        // Seen from far away the name would end up on the next stage.
        val far = Rect(Offset(40f, 40f), 26f)
        assertTrue(labels(LabelRules(Level.Ground), zoom = 1.0, places = listOf(stage), me = far).isEmpty())
        // Small places are exactly where their name is, so that one would be wrong elsewhere.
        assertTrue(labels(LabelRules(Level.Ground), places = listOf(bar), me = Rect(Offset(800f, 400f), 26f)).isEmpty())
        // Without space next to the visitor there is no name.
        assertTrue(labels(LabelRules(Level.Ground), places = listOf(stage), me = me, covered = listOf(Rect(at, 150f))).isEmpty())
    }

    @Test
    fun placeLabels_farAway_showsStagesAndSessionsFirst() {
        val hall = place(1, "Hall", PlaceKind.Building, 120.0, 410.0)
        val stage = place(2, "Stage", PlaceKind.Stage, 121.0, 411.0)
        val sessions = place(3, "Workshops", PlaceKind.Sessions, 220.0, 480.0)
        val bar = place(4, "Bar", PlaceKind.Bar, 221.0, 481.0)
        fun shownAt(zoom: Double) = labels(LabelRules(Level.Ground), zoom, places = listOf(hall, stage, sessions, bar)).map { it.place }
        assertEquals(listOf(stage), shownAt(0.6))
        assertEquals(listOf(stage, sessions), shownAt(1.6))
    }

    /** The c3lounge is a bar, but it fills Hall A2. */
    @Test
    fun placeLabels_barThatFillsAHall_showsFromFarAway() {
        val hall = place(1, "Hall A2", PlaceKind.Building, 120.0, 410.0)
        val lounge = place(2, "c3lounge", PlaceKind.Bar, 121.0, 411.0).copy(fillsHall = true)
        val label = labels(LabelRules(Level.Ground), zoom = 0.6, places = listOf(hall, lounge)).single()
        assertEquals(lounge to LabelStyle.IconAndText, label.place to label.style)
    }

    @Test
    fun placeLabels_navigating_showsOnlyTargetAndLandmark() {
        val rules = LabelRules(Level.Ground, selected = crowd.last(), landmark = crowd.first(), navigating = true)
        // The target is visible even from another floor.
        assertEquals(setOf(crowd.last(), crowd.first()), labels(rules).map { it.place }.toSet())
    }

    @Test
    fun placeLabels_movingMap_keepsNamesThatWereThere() {
        val shown = labels(LabelRules(Level.Ground, allNames = true)).map { it.place.id }.toSet()
        assertEquals(shown, labels(LabelRules(Level.Ground, allNames = true), before = shown).map { it.place.id }.toSet())
        val other = (1..200).first { it !in shown }
        assertTrue(other in labels(LabelRules(Level.Ground, allNames = true), before = setOf(other)).map { it.place.id })
    }

    @Test
    fun placeAt_farFromEverything_isNull() {
        val project = { place: Place -> camera.project(place.point) }
        val at = camera.project(crowd[5].point)
        assertEquals(crowd[5], placeAt(at + Offset(1f, 1f), emptyList(), crowd, Level.Ground, 24f, project))
        assertNull(placeAt(at - Offset(5000f, 0f), emptyList(), crowd, Level.Ground, 24f, project))
    }
}
