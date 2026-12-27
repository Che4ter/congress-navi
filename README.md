# Congress Navi

Unofficial Android app that shows the way at the 40C3. Map, search and routing work offline on the phone.

<p>
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.home_withPosition_dark.png" width="240" alt="Map with your position">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.destination_otherFloor_dark.png" width="240" alt="Way to a hall on another floor">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.navigation_aligned_dark.png" width="240" alt="Navigation">
</p>

## Features

- Search for assemblies, halls, food and toilets, with walking times
- Favorites: star a place, or hold any spot on the map to save it under a name of your own
- Shares a place or an exact spot as a c3nav link that also works without the app
- Navigation with compass and steps that finds a new way when you take a wrong turn
- Ways without stairs
- Opens c3nav links and `congressnavi://to/<place>`
- Finds and installs its own updates from the releases, unless you turn that off
- Ten languages, works with TalkBack

## Where you are

You tell the app once where you are, then it counts your steps. That needs no network.

If you agree, it can also find you by Wi-Fi. It then sends c3nav the access points of the congress that your phone hears, and c3nav works out the position, so it knows too. As an experiment the app can also learn places by their access points. That stays on the phone and is off by default.

## Install

Android 14 or newer. Download the APK from the [latest release](https://github.com/Che4ter/congress-navi/releases/latest) and open it. After that the app offers new versions itself.

## Build

```sh
./gradlew :app:assembleDebug
```

Tests, signing and releases are in [docs/building.md](docs/building.md). The [design](docs/superpowers/specs/2026-12-26-congress-navi-design.md) and the [rules for working on the code](AGENTS.md) are in German.

## Credits

Map and places come from [c3nav](https://40c3.c3nav.de). This app belongs neither to c3nav nor to the CCC.

## License

[GPL-3.0-or-later](LICENSE). The licence covers the code, not the map data of c3nav in `core/data/src/commonMain/resources`. Nobody has cleared yet whether that may be passed on.
