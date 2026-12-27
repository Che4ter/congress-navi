# Congress Navi

Inoffizielle Android-App, die am 40C3 den Weg zeigt. Suchen, «Los», dem Pfeil nach. Karte, Suche und Routing laufen ohne Netz auf dem Handy, in zehn Sprachen und auch mit TalkBack. Die Daten kommen von [c3nav](https://40c3.c3nav.de).

Die App gehört nicht zum CCC und nicht zu c3nav. Die Lizenz der Kartendaten ist ungeklärt, deshalb bleibt sie privat.

## Bauen

JDK 21 und das Android SDK mit Plattform 37.1 sind nötig.

```sh
./gradlew check            # Tests, Lint, Screenshots
./gradlew :app:assembleDebug
```

Für den Release braucht es einen eigenen Keystore. Der Pfad zu einer `keystore.properties` mit `storeFile`, `storePassword`, `keyAlias` und `keyPassword` steht in `~/.gradle/gradle.properties` als `congressnavi.keystore.properties`.

## Mehr

- [Design](docs/superpowers/specs/2026-12-26-congress-navi-design.md)
- [Plan](docs/superpowers/plans/2026-12-26-congress-navi.md)
- [Regeln für die Arbeit am Code](AGENTS.md)
- [Kartenpaket neu bauen](tools/map/README.md)
