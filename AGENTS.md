# Arbeiten am Code

Aufbau, Module und Entscheide stehen im [Design](docs/superpowers/specs/2026-12-26-congress-navi-design.md). Es gelten die Android-Regeln von [agent-buenzli](https://github.com/Che4ter/agent-buenzli) v0.10.0.

## Gate

`./gradlew check` muss vor jedem Commit mit `BUILD SUCCESSFUL` enden. Kotlin-Warnungen und Lint-Warnungen brechen den Build. Nur als Hinweis erscheinen die Lint-IDs `AndroidGradlePluginVersion`, `GradleDependency`, `NewerVersionAvailable` und `OldTargetApi`, weil sie von neuen Versionen abhängen und nicht vom Code.

Die CI läuft nur beim Release und mit `-Pcongressnavi.quick`. Damit fehlen Screenshots, ganze Wege und Gesten auf der echten Karte. Sie laufen nur hier, darum zählt das volle Gate vor dem Commit.

Commits gehören `Che4ter` und tragen keine Zeilen über Claude oder eine Session.

## Regeln

- Abhängigkeiten zeigen nur nach unten (UI, data und positioning, model). Kein Feature hängt von einem anderen Feature ab.
- Der Standort verlässt das Handy nur, wenn jemand auf «Standort teilen» tippt oder die WLAN-Ortung eingeschaltet hat. Mit ihr gehen die Access Points des Kongresses an c3nav, nie fremde Netze und nie die Position selbst. Er steht in keinem Log, ausser im Signalprotokoll, das jemand in den Einstellungen selber startet. Es läuft, bis jemand es ausschaltet, auch über das Schliessen der App hinweg. Es enthält, was die Sensoren messen, wo die App jemanden sieht, die gezeigte Route und von den Netzen nur Access Points des Kongresses. Es bleibt im Cache und verlässt das Handy nur über «Protokoll teilen». Solche Protokolle kommen nie ins Repo. Auf dem Handy liest ihn nur Taktfahrplan über den `PositionProvider`. Der Standort von Android dient nur der Frage, ob jemand am Kongress ist, und wird nie gespeichert. Wer «Orte lernen» einschaltet, speichert zu jedem Ort, den er selber setzt, die Access Points dort. Das bleibt ohne Zeitangabe auf dem Handy und fehlt in jedem Backup.
- c3nav wird geschont. Anfragen gibt es nur beim Öffnen der App (höchstens alle 15 Minuten), bei «Jetzt abgleichen», bei «Los» und bei eingeschalteter WLAN-Ortung (offen und in Bewegung alle 30 Sekunden, ohne Treffer immer seltener. Unterwegs bleibt es bei 30 Sekunden, oder 10, wenn Android die Suche nicht drosselt). Es gibt keine automatischen Wiederholungen.
- Updates der App gibt es nur in `:core:update` und `:feature:update`. Gefragt wird github.com höchstens alle 15 Minuten oder wenn jemand auf «Jetzt suchen» tippt, installiert wird nur auf Tippen. Der Hinweis steht nur auf dem Startblatt und in den Einstellungen, nie unterwegs.
- Versionen stehen nur in `gradle/libs.versions.toml`. Neue Plugins zusätzlich in `build.gradle.kts` mit `apply false` eintragen, sonst laden Module sie doppelt.
- Farben, Schriften und Icons kommen aus `:core:designsystem`. Rohe Farbwerte stehen nur dort.
- DTOs sind `internal`. In `:core:*` gilt `explicitApi()`, öffentliche Deklarationen haben KDoc.
- Jeder sichtbare Text steht in `values` (Englisch), `values-de` (Hochdeutsch mit ss und «») und den acht weiteren Sprachen.
- `:structure-test` prüft in allen Modulen vier dieser Regeln. Zeit kommt aus der Uhr des Containers, niemand schreibt in den Log von Android, kein Test schläft, und rohe Farbwerte stehen nur im Designsystem. Eine Ausnahme braucht `@Suppress("<Id>") // reason: <Grund>` in der Zeile darüber.
- Tests heissen `unit_state_result` und nutzen Fakes aus `:core:testing`.

## Neues Modul

1. In `settings.gradle.kts` mit `include(":core:name")` oder `include(":feature:name")` eintragen.
2. `build.gradle.kts` mit genau einem Convention Plugin anlegen. Namespace, SDK, JDK, Lint und Tests kommen vom Plugin.

| Plugin | Für |
|---|---|
| `congressnavi.kmp.library` | reine Logik und Daten, Targets android und jvm, Tests in `commonTest` oder `jvmTest` |
| `congressnavi.android.library` | Android-Module. Mit `alias(libs.plugins.kotlin.compose)` dazu kommen Compose, Robolectric und Roborazzi. |
| `congressnavi.android.feature` | Screens. Bringt Compose, Lifecycle, `:core:data`, `:core:designsystem`, `:core:model` und `:core:testing` mit. |

3. Das Modul in `app/build.gradle.kts` als Abhängigkeit eintragen, damit es auch vom Lint der App erfasst wird.

## Stolpersteine

- **Oben auf dem Plan ist nicht Norden**, sondern 36.92° im Uhrzeigersinn davon. Alle Richtungen in der App sind Grad auf dem Plan. Umgerechnet wird nur in `planBearingOf`.
- y wächst auf dem Plan nach oben und auf dem Bildschirm nach unten. Umgerechnet wird nur in `MapCamera`.
- Der `RouteTracker` bekommt immer die rohe Position. Mit der auf den Weg gezogenen Position würde er nie merken, dass jemand falsch läuft.
- Eine fehlende Route kommt von c3nav mit HTTP 200 und einem Feld `error`.
- Compose-Tests brauchen die Regeln aus `androidx.compose.ui.test.junit4.v2`. Die alten sind deprecated und brechen den Build.
- In `:app` ersetzt `TestApplication` die echte Application (`app/src/test/resources/robolectric.properties`).
- Ein Screenshot ändert sich nur mit Absicht. Danach das Modul mit `recordRoborazziDebug` neu aufnehmen und das Bild ansehen.
- Was man in der App merkt, kommt auf Englisch und kurz in `CHANGELOG.md`. Signieren und Releases stehen in [building.md](docs/building.md). Signiert wird nur in GitHub Actions, Keys und Passwörter kommen nie ins Repo oder in einen Log.
- Änderungen an der Ortung zuerst mit einem echten Signalprotokoll prüfen, `:core:data:replay` spielt es ab. Einen Release macht `tools/release.sh`, beides steht in [building.md](docs/building.md).
- Die Karte neu bauen geht mit `tools/map`, siehe [Anleitung](tools/map/README.md).
