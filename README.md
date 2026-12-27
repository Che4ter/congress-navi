# Congress Navi

Unofficial Android app that shows the way at the 40C3. Map, search and routing work offline on the phone.

<p>
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.home_withPosition_dark.png" width="240" alt="Map with your position">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.destination_otherFloor_dark.png" width="240" alt="Way to a hall on another floor">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.navigation_aligned_dark.png" width="240" alt="Navigation">
</p>

## Features

- Search for assemblies, halls, food and toilets, with walking times
- Navigation with compass and steps that finds a new way when you take a wrong turn
- Ways without stairs
- Opens c3nav links and `congressnavi://to/<place>`
- Finds and installs its own updates from the releases, if you want
- Ten languages, works with TalkBack

You tell the app once where you are, then it counts your steps. It does not locate you by itself.

## Install

Android 14 or newer. Download the APK from the releases and open it.

## Build

```sh
./gradlew :app:assembleDebug
```

Tests, signing and releases are in [docs/building.md](docs/building.md). The [design](docs/superpowers/specs/2026-12-26-congress-navi-design.md) and the [rules for working on the code](AGENTS.md) are in German.

## Credits

Map and places come from [c3nav](https://40c3.c3nav.de). This app belongs neither to c3nav nor to the CCC.

## License

[GPL-3.0-or-later](LICENSE). The licence covers the code, not the map data of c3nav in `core/data/src/commonMain/resources`. Nobody has cleared yet whether that may be passed on, so this repository stays private.
