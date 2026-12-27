> **Status (2026-12-26):** current — building

# Congress Navi Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Installierbare Android-App, die am 40C3 ohne Netz den Weg zu jedem Ort zeigt und unterwegs in die richtige Richtung führt.

**Architecture:** Reine Logik (Karte, Router, Führung, Filter, Suche, Links) in `:core:model`, Daten und c3nav in `:core:data`, Sensoren in `:core:positioning`, Screens in zwei Feature-Modulen. Die ganze Karte liegt als Paket in der APK.

**Tech Stack:** Kotlin 2.5.0, AGP 9.5.3, Gradle 9.9.4, Compose BOM 2026.12.00, Navigation 3 1.2.2, Lifecycle 2.11.1, Activity 1.13.1, DataStore 1.3.0, OkHttp 5.5.1, kotlinx-serialization 1.13.0, Coroutines 1.11.0, Robolectric 4.18.1, Roborazzi 1.84.0

**Spec:** docs/superpowers/specs/2026-12-26-congress-navi-design.md

**Ausführung:** Nativ in einer Session, danach ein unabhängiges Review über alles. Die Tasks hängen eng an denselben Typen.

## Global Constraints

- minSdk 34, compileSdk 37.1, targetSdk 37, JDK 21, applicationId `app.congressnavi`
- Versionen nur in `gradle/libs.versions.toml`, keine Alpha- oder RC-Versionen
- `allWarningsAsErrors`, Lint `warningsAsErrors`, `explicitApi()` in `:core:*`
- Kein Feature hängt von einem anderen Feature ab. DTOs sind `internal`.
- Sichtbare Texte in `values` (Englisch) und `values-de` (Hochdeutsch, ss, «»), keine Doppelpunkte oder Gedankenstriche als Satztrenner
- Farben nur in `:core:designsystem`. Gelb `#FAB93E` nur für dich, deinen Weg und die Hauptaktion.
- Touch-Ziele mindestens 48 dp, Tests mit Fakes, Namen als `unit_state_result`
- Der Standort steht in keiner Anfrage und in keinem Log. User-Agent `CongressNavi/<version>`.
- Kein Code aus c3nav
- Gate vor jedem Push: `./gradlew check` mit `BUILD SUCCESSFUL`

## Review Focus

1. Kompass und Plan sind gegeneinander verdreht. Erwartet: Pfeil stimmt. (Task 1, `planBearingOf_trueNorth_pointsUpLeft`)
2. Jemand läuft falsch, während die Anzeige am Weg klebt. Erwartet: neuer Weg. (Task 5, `tracker_leavesRoute_reroutesAfterFourSeconds`)
3. Ein Link enthält Müll oder einen unbekannten Ort. Erwartet: Suche statt Absturz. (Task 2, `parse_foreignOrBrokenLinks_returnsNull`)
4. Das nächste WC ist gesperrt. Erwartet: das nächste offene. (Task 3, `nearest_closedPlace_isSkipped`)
5. Erster Start im Flugmodus. Erwartet: Karte, Suche und Weg funktionieren. (Task 3, `places_withoutNetwork_comeFromPack`)

---

## Meilenstein 1: Karte, Suche, Weg (APK 0.1)

### Task 1: Kartenmodell und Router

**Files:** `core/model/src/commonMain/.../{Level,MapPoint,Place,FloorMap,WalkGrid,Route,Router}.kt`, Tests `{MapPointTest,RouterTest}.kt`

**Interfaces:** Produces `MapPoint(x, y, level)`, `planBearingOf(trueBearing)`, `turnDegrees(from, to)`, `WalkGrid.isWalkable/isClear`, `Router(grid, links).reach(start, stepFree): Reach?`, `Reach.metresTo(target): Double?`, `Reach.routeTo(target): Route?`, `Route.points/steps/metres/seconds(speed)`

- [x] Tests: `planBearingOf_trueNorth_pointsUpLeft` (0 ergibt 323,08), `turnDegrees_acrossTop_takesShortWay` (350 nach 10 ergibt 20), `routeTo_wallBetween_goesThroughGap`, `routeTo_upperFloor_usesEscalatorOnlyUpwards`, `routeTo_stepFree_usesElevator`, `routeTo_enclosedTarget_returnsNull`
- [x] Implementieren, `./gradlew :core:model:jvmTest`

### Task 2: Suche und Links

**Files:** `core/model/.../{PlaceSearch,MapLink}.kt`

**Interfaces:** Produces `searchPlaces(places, query, metres: (Place) -> Double?): List<Place>`, `parseMapLink(uri): MapLink?`, `findMapLink(text): MapLink?`, `MapLink(target: LinkTarget, from: LinkTarget?, stepFree, startsAt)`, `LinkTarget.Slug|Spot`, `Place.webLink()`

- [x] Tests: `search_bar_listsBarsFirst`, `search_gridSquare_findsPlace`, `parse_placeLink_returnsSlug`, `parse_routeLink_returnsBothEnds`, `parse_ownScheme_readsOptions`, `parse_coordinate_isClampedToPlan`, `parse_foreignOrBrokenLinks_returnsNull` (fremder Host, `/editor/`, 101 Zeichen, Leerzeichen, leer), `find_textWithLink_returnsFirst`

### Task 3: Kartenpaket, Orte und c3nav-Client

**Files:** `core/data/.../{MapPackLoader,PlaceParser,PlaceRepository,SettingsRepository,ReachabilityRepository,DataContainer}.kt`, `.../network/C3navClient.kt`, Ressourcen `map-pack.json`, `locations-{de,en}.json`, `core/testing/.../Fakes.kt`, `tools/map/`

**Interfaces:** Produces `PlaceRepository.places: StateFlow<List<Place>>`, `refresh(): RefreshResult`, `SettingsRepository.settings: Flow<Settings>` und `update { }`, `ReachabilityRepository.check(place, stepFree): Reachability {Open, Closed, Unknown}`, `DataContainer.mapPack(): MapPack`

- [x] Tests: `pack_allFloors_haveWallsAndGrid`, `route_everyOpenPlace_isReachable` (höchstens 1% ohne Weg), `route_comparedWithC3nav_medianWithinTwentyPercent` (79 gespeicherte Routen), `places_withoutNetwork_comeFromPack`, `parse_unknownGroupAndMissingPoint_keepsRest`, `nearest_closedPlace_isSkipped`, `refresh_sameVersion_asksOnlyOnce`, `check_serverError_isUnknown`, `check_request_containsNoPosition`, `client_expiredKey_renewsOnce`

### Task 4: Theme, Karte und Screens

**Files:** `core/designsystem/...`, `feature/map/.../{MapCanvas,MapCamera,Labels,MapScreen,MapViewModel,...}.kt`, `feature/settings/...`, `app/...`

**Interfaces:** Produces `MapCamera(center, scale, rotation).project/unproject`, `placeLabels(candidates, camera, …): List<PlacedLabel>`, `MapViewModel.state: StateFlow<MapUiState>`, `MapRoute(viewModel, onOpenSettings)`, `SettingsRoute(viewModel, onBack)`

- [x] Tests: `project_unproject_returnsSamePoint` mit Drehung, `zoomAround_finger_staysOnSpot`, `placeLabels_crowdedHall_neverOverlap`, `placeLabels_namesOn_showsAssembliesWhenZoomedIn`, ViewModel `tapCategory_wc_opensNearestOpenWc`, `openLink_unknownPlace_opensSearchWithText`, `openLink_whileNavigating_asksFirst`, Roborazzi Start, Ziel, Suche, hell und dunkel, Schrift 200%, Querformat
- [x] Signierte APK bauen, `apksigner verify`

## Meilenstein 2: Unterwegs (APK 0.2)

### Task 5: Führung

**Files:** `core/model/.../{RouteTracker,Guidance,PositionFilter,WalkingSpeed}.kt`

**Interfaces:** Produces `RouteTracker(route).update(raw, accuracy, atMillis): Progress`, `Progress(along, offRoute, step, metresToChange, metresLeft, bearing, shown, decision)`, `TurnHint.of(heading, bearing)`, `landmarkAhead(route, progress, places, current): Place?`, `PositionFilter.reset/step/changeLevel`, `estimate`

- [x] Tests: `turnHint_*` für 34, 36 und 140 Grad, `tracker_leavesRoute_reroutesAfterFourSeconds`, `tracker_noisyPosition_keepsRoute`, `tracker_walksBack_keepsRoute`, `tracker_poorAccuracy_asksInsteadOfRerouting`, `tracker_secondReroute_waitsTenSeconds`, `filter_stepsAlongAisle_movesAndStaysOffWalls`, `filter_withoutFix_growsAccuracy`, `landmark_barAhead_beatsAssembly`

### Task 6: Sensoren und Navigation

**Files:** `core/positioning/.../{HeadingSource,StepSource,PositionEngine}.kt`, `feature/map/.../{NavigationBox,NavigationState}.kt`

**Interfaces:** Produces `PositionEngine.position: StateFlow<Position?>`, `heading: StateFlow<Heading?>`, `setPosition(point)`, `start()`, `stop()`

- [x] Tests: `heading_disturbedField_becomesUnknownAfterMinute`, `heading_declinationAndPlan_areApplied`, ViewModel `start_facingAway_saysTurnAround`, `change_confirmed_movesToNextFloor`, `noStepSensor_showsNext`, `arrival_isClockTime`
- [x] Karte dreht mit, Kompassknopf, Zentrieren, Vibration, Bildschirm bleibt an

## Meilenstein 3: Review, Accessibility, Sprachen (APK 0.3)

- [x] Review aus vier Blickwinkeln, danach auf Inkonsistenzen und Accessibility. Befunde mit Tests behoben.
- [x] Zoomen ohne zwei Finger, Knöpfe, Tastatur
- [x] Ohne Treppen auch ohne gezeichnete Stufen, `RouteStep.Walk.hasSteps`
- [x] «Leichter bedienen» mit `onWheels`, `zoomButtons`, `simpleFont`
- [x] Zehn Sprachen
- [ ] TalkBack, Tastatur und Rollstuhl auf echten Geräten vor Ort

## Meilenstein 4: Mehr Quellen

### Task 7: Luftdruck, WLAN und RTT

- [x] `FloorDetector` aus Luftdruck mit Tests `floorDetector_escalator_reportsOneFloorUp`, `floorDetector_weatherDrift_staysOnFloor`
- [ ] WLAN-Scan und RTT hinter einer Einstellung, die aus ist. Einschalten erst nach einem positiven Test vor Ort.
