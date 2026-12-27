# Congress Navi - 40C3

Android app that shows the way at the 40C3. Map, search and routing work offline on the phone.

<p>
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.home_withPosition_dark.png" width="32%" alt="Map with your position">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.destination_otherFloor_dark.png" width="32%" alt="Way to a lecture hall on another floor">
  <img src="feature/map/src/test/screenshots/app.congressnavi.feature.map.MapScreenshotTest.navigation_aligned_dark.png" width="32%" alt="Navigation with the next instruction and the arrival time">
</p>

- Search for assemblies, halls, food, bars and toilets, with walking times
- Navigation that finds a new way when you take a wrong turn, also without stairs
- Finds you by Wi-Fi if you want, then counts your steps and notices when you change floors
- Favorites, also for any spot on the map under a name of your own
- Shares a place or an exact spot as a c3nav link, and opens such links
- Opens the schedule of a hall in [Taktfahrplan](https://github.com/Che4ter/taktfahrplan)
- Large text, built for screen readers but not tried with TalkBack on a phone yet
- English, German, French, Italian, Spanish, Dutch, Polish, Romanian, Russian and Ukrainian

This is a private project and belongs neither to c3nav nor to the CCC.

## Install

Get the APK from the [latest release](https://github.com/Che4ter/congress-navi/releases/latest). Needs Android 14 or newer. After that the app tells you when there is a [new version](CHANGELOG.md) and installs it if you want.

## Privacy

No account, no tracking, no server of our own. c3nav learns which destination you choose. With Wi-Fi positioning it also gets the access points of the congress that your phone hears, so it knows roughly where you are. Only Taktfahrplan may read your last position on the phone.

## Known gaps

New walls and ways need a new version of the app. The map does not know ramps, door widths or broken elevators, and a few stairs and escalators are missing. If you find one, [open an issue](https://github.com/Che4ter/congress-navi/issues).

## Build

```sh
./gradlew :app:assembleDebug
```

Needs JDK 21 and the Android SDK. More in [Building](docs/building.md). Design and notes for contributors are in German, see [design](docs/superpowers/specs/2026-12-26-congress-navi-design.md), [AGENTS.md](AGENTS.md) and [map data](tools/map/README.md).

## Credits

Map and places from [c3nav](https://40c3.c3nav.de).

## License

The code is [GPL-3.0-or-later](LICENSE). That does not cover the map data of c3nav in `core/data/src/commonMain/resources`. Nobody has cleared yet whether that may be passed on.
