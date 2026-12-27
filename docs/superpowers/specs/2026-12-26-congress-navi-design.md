> **Status (2026-12-27):** current — building
Spec review: 2026-12-26, unabhängiger Builder Check mit 5 Fragen und 14 Mängeln, alle eingearbeitet. Umsetzung ohne weitere Freigabe, wie von Che4ter verlangt.

# Congress Navi, Android-App für den 40C3

**Ziel:** Auf dem Handy in wenigen Sekunden einen Ort am Kongress finden und hinlaufen. Kartendaten und Routen kommen von c3nav.

**Abgrenzung:** Die App liest nur. Kein Editor, kein Login, keine Quests, kein Melden von Kartenfehlern, kein Live-Standort unter Freunden, weil es kein eigenes Backend gibt.

**Mockup:** Variante D ist die Vorlage für Ablauf und Look. Der Link steht unten bei «Varianten». Wo Spec und Mockup sich widersprechen, gilt der Spec.

**Warum:** c3nav findet Wege, ist unterwegs auf dem Handy aber mühsam, und die Ortung springt. Erfolg heisst, dass jemand ohne Erklärung das nächste WC findet und nie überlegen muss, in welche Richtung es losgeht.

**Scheitern wäre,** wenn die App in die falsche Richtung schickt, eine genaue Position vortäuscht, c3nav belastet oder ohne Netz leer bleibt.

## Entscheide

| Thema | Entscheid |
|---|---|
| Name, applicationId | «Congress Navi», `app.congressnavi`. Kein offizielles Branding von CCC oder c3nav. |
| SDK, UI, Sprachen, DI | wie Taktfahrplan. minSdk 34, targetSdk 37, compileSdk 37.1, Compose, Material 3 Expressive, Navigation 3, zehn Sprachen (siehe «Sprachen»), manuelle DI. |
| Build | `build-logic`, Versionskatalog und Lint-Regeln aus Taktfahrplan übernehmen, Plugin-IDs umbenennen |
| Code von c3nav | keiner. Eigener Client gegen die öffentliche API `/api/v2`. |
| Karte | Vektorkarte im Stil des 40C3, als Paket in der App. Eigene Compose-Komponente, kein WebView. |
| Look | 40C3 Styleguide. Jersey 10 für Titel und Kartenbeschriftung, Hack für Text, eckige Boxen mit 2 dp Rand. Gelb `#FAB93E` steht nur für dich, deinen Weg und die eine Hauptaktion. |
| Account | keiner. Der Key ist die Konstante `anonymous`, die c3nav allen Gästen gibt. Eine Session braucht es nicht, sie würde nur etwas auf dem Server ablegen. |
| Speicher | Kein Room. Die Orte sind eine Liste mit 1000 Einträgen, die ohnehin ganz im Speicher liegt, damit Suche und Karte sofort reagieren. Favoriten und Verlauf sind kurze ID-Listen. |
| Reihenfolge | 1. Karte, Suche, Zielkarte, Weg, Links, Prüfung der Erreichbarkeit (APK 0.1). 2. Navigation mit Drehen, Schritten, Rerouting, Ankunft und Etagenwechsel von Hand oder per Luftdruck (APK 0.2). 3. Review, Accessibility und Sprachen (APK 0.3). 4. WLAN und RTT, erst nach einem positiven `locate`-Test vor Ort. |
| Verteilung | nur privat per Sideload. Ein Push auf den Branch `release` baut, signiert und prüft die APK in GitHub Actions und legt einen Entwurf an, siehe [building.md](../../building.md). Öffentlich erst nach Rücksprache mit dem c3nav-Team. |
| Updates | Der Updater von Taktfahrplan, übernommen in 0.6.1. Die App liest `latest.json` vom neusten Release auf GitHub, lädt die APK, prüft Hash, Paket, Version und Zertifikat und übergibt sie Android. Ein eigener Weg, weil es keinen Store gibt. |
| Lizenz | GPL-3.0-or-later für den Code, ohne die Kartendaten von c3nav |

## Was besser wird als in c3nav

| Heute | Congress Navi |
|---|---|
| Start mit zwei leeren Suchfeldern | «Wohin?» und vier Knöpfe, WC, Essen, Bar und Säle. Alles Weitere steckt in der Suche. |
| «Nächstes WC» braucht mehrere Schritte | Ein Tipp. c3nav akzeptiert eine Ortsgruppe als Ziel und wählt den nächsten Ort daraus. |
| Route als lange Liste mit bis zu 60 Punkten | Wenige Etappen, eine pro Halle, Treppe oder Etage. Unterwegs steht nur die aktuelle Anweisung da, ein Tipp darauf zeigt alle. |
| Etage selber umschalten | Die Karte folgt der Etage der aktuellen Etappe |
| Treppen meiden steckt in den Optionen | «Ohne Treppen» direkt unter «Los». Das heisst ohne bekannte Treppen und Rolltreppen, auch ohne die Stufen innerhalb einer Etage, die c3nav zeichnet. Über Rampen, Schwellen, Türbreiten und defekte Aufzüge sagen die Daten nichts. Das steht direkt unter der Auswahl, und die App verspricht nicht «rollstuhlgängig». |
| Der Standort springt oder fehlt | Sichtbarer Genauigkeitskreis, Schritte statt Sprünge, Korrektur mit einem Tipp auf die Assembly neben dir |
| Ohne Netz geht nichts | Karte, Orte, Suche und Routen gehen ganz ohne Netz, auch beim ersten Start |

## Bedienung

Der Ablauf bestimmt, was du tun musst. Alles Weitere ist nur Anzeige oder steckt hinter einem Tipp.

| Schritt | Inhalt |
|---|---|
| Start | Standortbox mit Genauigkeit und «Stimmt nicht», Suchfeld «Wohin?», Zahnrad für die Einstellungen, vier Knöpfe für Kategorien |
| Suche | Favoriten, Zuletzt, übrige Kategorien, Einstellungen |
| Ziel | Titelbalken mit Stern, Gehzeit, Weg als Linie mit allen Etagenwechseln, «Los», «Ohne Treppen» |
| Unterwegs | gelbe Box mit Richtungspfeil, Distanz, sichtbarem Ort und der nächsten Anweisung, Karte in Blickrichtung, Restzeit, «Beenden». Ein Tipp auf die Box zeigt alle Schritte und «Ich bin woanders», danach rechnet die App den Weg neu. |

- **Kategorie antippen:** Bei austauschbaren Zielen wie WC, Essen und Bar nimmt die App den nächsten Ort und zeigt gleich den Weg. Kennt sie den Standort nicht genau genug, zeigt sie die Liste. Säle und Sessions öffnen eine Liste.
- **Vier Knöpfe konfigurierbar:** Standard sind WC, Essen, Bar und Säle. Ein langer Druck auf einen Knopf oder die Einstellungen öffnen die Auswahl. Es sind immer genau vier verschiedene. Gespeichert wird die Reihenfolge der Kategorie-Keys in DataStore, unbekannte Keys fallen auf den Standard zurück.
- **Zahnrad:** steht seit dem 27.12. neben «Wohin?», weil niemand den langen Druck errät.
- **Etagenwähler:** ein einzelner Knopf, der beim Antippen aufklappt. Offen markiert er die Etagen der Route und die eigene.
- **Standortknopf:** ein Fadenkreuz, das immer da ist. Mit Standort zentriert es die Karte, ohne fragt es «Wo bist du?». Beim ersten Tippen fragt Android nach dem ungefähren Standort, damit die App merkt, wenn du nicht vor Ort bist. Nach einem Nein fragt der Knopf nicht mehr. Unterwegs folgt die Karte von selbst, dort erscheint es erst, wenn sie verschoben ist. So entschieden am 27.12., weil der Knopf mit Barbara nur manchmal da war und so nicht zu finden war.
- **Beschriftung:** Am Start stehen nur Säle, Hallen, Sessions und Bars auf der Karte, bei zu wenig Platz in dieser Reihenfolge, unterwegs nur Hallen, das Ziel und der sichtbare Ort voraus. Steht der Marker auf dem Namen eines Saals, rückt der Name ohne Icon daneben, aber höchstens 20 m. Weiter weg läge er auf dem Nachbarsaal.
- **Knopf «Namen»:** blendet alle Assemblies, Habitate und Projekte ein. Namen überlappen nie. Sie erscheinen erst, wenn etwa eine halbe Halle auf dem Screen ist (4.5 dp pro Meter), vorher hätten nur ein paar zufällige Platz. Beim Reinzoomen kommen weitere dazu. Der Knopf merkt sich den Zustand und gilt auch unterwegs, dort sind die zusätzlichen Namen blasser als Ziel und Wegpunkt.
- **Auswahl auf der Karte:** Ein Tipp auf einen Namen oder auf eine Fläche öffnet die Zielkarte des nächsten Orts im Umkreis von 24 dp. Liegt dort nichts, schliesst der Tipp eine offene Karte.
- Querformat: links eine Spalte mit Standort oder Anweisung, Meldungen und Sheet, rechts die Karte über die ganze Höhe.
- **Zoomen mit einem Finger:** Doppeltipp halten und ziehen, dazu Mausrad, Tasten + und - und auf Wunsch zwei Knöpfe auf der Karte.
- **«Beenden»** führt zurück auf die Zielkarte. Ein Tipp aus Versehen kostet so nur einen zweiten.
- TalkBack liest nur neue Etappen und neue Richtungen vor, nicht jeden Meter.
- Neue Knöpfe auf Start, Karte oder Navigation brauchen einen Entscheid im Spec.

## Module

| Modul | Art | Aufgabe | Hängt ab von |
|---|---|---|---|
| `:app` | Android | Application, Activity, Navigation-Keys und `NavDisplay`, Container, Intents | alle |
| `:core:model` | KMP | Ort, Etage, Kartengeometrie, Router, Führung, Suche, Link-Parser, Partikelfilter. Reine Logik. | nichts |
| `:core:data` | KMP | c3nav-Client, DataStore, Repositories, Laden des Kartenpakets | model |
| `:core:positioning` | KMP | Standort und Blickrichtung aus Schritten, Kompass und Luftdruck, später WLAN und RTT. Die Rechnung ist reine Logik, nur das Lesen der Sensoren ist Android. | model |
| `:core:designsystem` | Android | Theme, Farbrollen, Fonts, Icons, Farbe und Icon pro Ortsart, Bausteine wie Box und Hauptknopf | model |
| `:core:testing` | KMP | Fakes und Fixtures | model, data, positioning |
| `:core:update` | Android | neue Versionen auf GitHub finden, laden, prüfen und installieren | nichts |
| `:feature:map` | Android | Karte mit Suche, Zielkarte und Navigation | designsystem, data, positioning |
| `:feature:settings` | Android | Schnellknöpfe, Gehtempo, ohne Treppen, Ortung, Links öffnen, Stand der Daten | designsystem, data |
| `:feature:update` | Android | Hinweis auf dem Startblatt und Abschnitt in den Einstellungen | designsystem, update |

## Daten

Geprüft am 26.12. mit einem Gast-Key gegen `40c3.c3nav.de`.

| Daten | Quelle | Speicher | Offline |
|---|---|---|---|
| Orte (1015, davon 1003 suchbar) | Startbestand in der APK, danach `GET /map/locations/` | Datei im App-Speicher, atomar ersetzt | voll nutzbar |
| Kartenversion | `GET /updates/fetch/`, Feld `last_map_update` | DataStore | letzter Stand |
| Kartenpaket | Hindernisse aus der API, Wände und Zonen aus den Kacheln nachgezeichnet, gebaut mit einem Skript | in der APK | voll nutzbar |
| Route | lokal gerechnet, `POST /routing/route/` nur zur Prüfung der Erreichbarkeit | Prüfergebnis pro Kartenversion in DataStore | voll nutzbar, mit Hinweis «Weg nicht geprüft» |
| Favoriten, Verlauf, Einstellungen | Eingaben | DataStore | voll nutzbar |

- **Sync:** Beim Start fragt die App nach der Kartenversion. Ist die Version neu, vergleicht sie auch die Orte, höchstens alle 30 Minuten. Sonst reicht das alle 6 Stunden. Der Grund ist, dass sich die Listen während des Kongresses mehrmals pro Stunde ändern. Wände und Wege kommen nur mit einer neuen App. Die Warnung davor steht nur bei Orten, die im Paket fehlen oder seither mehr als 5 m verschoben sind, zusammen mit einem Knopf zu c3nav.
- **Grundriss:** Die API gibt Gästen keine Geometrie von Gebäuden, Räumen und Türen. Wände und Zonen stammen deshalb aus den Kacheln.
- **Routenoptionen:** `options_override` wirkt nur für die einzelne Anfrage. Die gespeicherten Optionen der Session bleiben unverändert. Die Anfrage muss `mode`, `walk_speed`, `restrictions` und `way_types` vollständig enthalten, sonst antwortet der Server mit einem Fehler.

## Regeln

- **Suche:** läuft lokal über Titel in beiden Sprachen, Slug, Zusatzbegriffe und Planquadrat. Rangfolge ist ganzes Wort im Titel, Kategorie, Wortanfang, Rest, bei Gleichstand die Gehzeit.
- **Etappen:** Aufeinanderfolgende Punkte ohne neue Anweisung gehören zusammen. Ein Etagenwechsel ist immer eine eigene Etappe.
- **Nächster Ort einer Kategorie:** braucht einen Startpunkt. Ohne genauen Standort kommt die Liste, geordnet nach Luftlinie, und erst die Karte des gewählten Orts fragt «Wo bist du?».
- **Zeiten:** Gehzeiten rechnet die App selber, siehe «Gehzeit und Ankunft».
- **Texte:** Ortsnamen in der App-Sprache aus dem Feld `titles` von c3nav, Rückfall auf die andere Sprache. Anweisungen kommen aus den String-Ressourcen der App.

## Screens, actors and data flow

| Flow | Screen (new/existing) | Route, access scope | Actor, where checked | Reads from | Writes through, dedupe key | Updated by (topic, message) | Reference module, difference |
|---|---|---|---|---|---|---|---|
| Ort finden | `MapScreen` (new) | `MapKey`, App | Besucher, keine Rollen | `PlaceRepository.data` (new) | `SettingsRepository.addRecent` (new), Orts-ID | `places`-Flow | none |
| Ort und Weg ansehen | `MapScreen`, Sheet (new) | `MapKey`, App | Besucher, keine Rollen | `PlaceRepository.data`, `Router` (new) | `SettingsRepository.toggleFavorite` (new), Orts-ID | `places`-, `favorites`-Flow | none |
| Knöpfe wählen | `SettingsScreen` (new) | `SettingsKey`, App | Besucher, keine Rollen | `SettingsRepository.settings` (new) | `SettingsRepository.update` (new), Liste der Keys | `settings`-Flow | none |
| Hinlaufen | `MapScreen`, Routen-Sheet (new) | `MapKey`, Modus Navigation, App | Besucher, keine Rollen | `GuidanceSession` (new) | keine | `route`-Flow, `position`-Flow | none |
| Standort bestimmen | `MapScreen` (new) | `MapKey`, App | Besucher, Berechtigung im System | `Positioning.position` (new) | keine | `position`-Flow | none |
| Einstellen | `SettingsScreen` (new) | `SettingsKey`, App | Besucher, keine Rollen | `SettingsRepository.settings` (new) | `SettingsRepository.update` (new), Feldname | `settings`-Flow | none |

Jeder Screen hat genau einen `UiState` mit `Loading` und Inhalt. Fehler stehen als Feld im Inhalt, damit die Karte sichtbar bleibt. Rotation ändert nichts am Zustand. Nach einem Prozess-Tod kommen der offene Ort mit «Ohne Treppen» und Startzeit sowie der letzte Standort zurück, eine laufende Navigation nicht. Der Standort kommt mit grösserem Kreis zurück und ist nach 15 Minuten vergessen.

## Kartendarstellung

- **Quelle:** Hindernisse aus der API, Rest aus den Kacheln ohne Beschriftung. Verarbeitet wird das beim Bauen des Kartenpakets, nicht auf dem Handy.
- **Obendrauf:** Beschriftung, Marker, Route und Genauigkeitskreis.
- **Echte Geometrie:** Gibt das c3nav-Team Zugriff, ersetzt sie die nachgezeichneten Wände, ohne dass sich die Bedienung ändert.
- **Position der Etage:** Die Karte folgt der Etage der Etappe.

### Vektorkarte

- Die Karte wird aus Flächen gezeichnet und bleibt in jeder Zoomstufe und Drehung scharf. Kacheln zeigt die App selber nie an.
- **Hindernisse** (Tische, Bühnen, Tresen) kommen direkt aus der c3nav-API, samt echter Höhe. Sie werden als niedrige Körper gezeichnet, ein Tresen ist also höher als ein Tisch. Treppenstufen sind einzelne Linien.
- **Wände, Räume und Zonen** gibt c3nav Gästen nicht als Geometrie. Ein Skript zeichnet sie aus den Kacheln nach (Farbklassen, geglättete Konturen). Alle fünf Etagen brauchen zusammen rund 160 KB gzip.
- **Details nach Zoom:** weit weg nur Hallen und Zonen, dann Wände und Treppen, ab rund 3 px pro Meter Tische.
- Der Seitenversatz zeigt immer nach unten auf dem Screen, auch bei gedrehter Karte. Das Licht bleibt damit ruhig.
- Zonenfarben folgen dem Styleguide, im Dark Mode mit eigenen dunklen Tönen, weil Violett über Grün sonst grau wird.
- Ein Hintergrund-Thread zeichnet den Ausschnitt in eine Bitmap, etwas grösser als der Screen. Bei Gesten und beim Mitdrehen verschiebt, dreht und skaliert Compose nur dieses Bild, bis das nächste fertig ist. In Bewegung reicht die halbe Auflösung, im Stand kommt die volle. Beschriftung, Weg und Standort zeichnet Compose in jedem Frame frisch darüber.
- Die Frame-Zeit hängt damit nicht von der Menge der Geometrie ab. Ziel ist ein P95 der Frame-Zeit unter 16 ms auf dem Handy, das am Kongress benutzt wird.
- Bei neuer Kartenversion entsteht das Paket neu. Bis dahin gilt das alte, mit Hinweis auf den Stand.

## Ortung

Schwerpunkt der App. Nur im Vordergrund, erst nach dem ersten Tippen auf den Standort.

| Baustein | Aufgabe |
|---|---|
| Korrektur von Hand | «Stimmt nicht» zeigt die nächsten Orte. Ein Tipp setzt die Position. Funktioniert ohne Netz und ohne WLAN-Ortung. «Ich bin nicht vor Ort» löscht sie. |
| Vergessen | War die App länger als 15 Minuten nicht offen, gilt die Position nicht mehr. Unterwegs fragt sie stattdessen nach. |
| Nicht vor Ort | Wer es erlaubt, dessen Handy prüft beim Öffnen und beim Tippen auf den Standortknopf mit dem ungefähren Standort, ob es am Kongress ist. Ist es auch mit der angegebenen Ungenauigkeit weiter als 600 m von der Mitte des Plans weg, vergisst die App die Position und sagt es. Wer danach trotzdem einen Ort wählt, etwa um zuhause zu planen, behält ihn. Unterwegs prüft sie nicht. Zum Führen taugt dieser Standort nicht. |
| Schritte und Richtung | Schrittdetektor, bis 2 s verzögert. Der Filter kennt die Route nicht, siehe «Falsch gelaufen». |
| Kompass | In dieser Reihenfolge: fertiger Kompass (Geomagnetic Rotation Vector), Magnetfeld, rohes Magnetfeld. Meldet eine Quelle 1 s nichts, zählt die nächste. Der Rotation Vector zählt nicht, weil er ohne Magnetsensor einen Norden erfindet. Auf einem Pixel 10 Pro blieben die ersten zwei stumm, und auch eine andere App zeigte dort kein Magnetfeld. Das Signalprotokoll nennt darum alle Sensoren und wie oft sie sich meldeten. |
| Ohne Kompass | Der Gyro kennt die Form des Wegs, aber nicht den Norden. Zwei bekannte Positionen, die rund 40 m auseinander liegen, liefern ihn (`NorthFinder`). Stimmen Weg und Positionen nicht überein, bleibt die Richtung offen. Wände zählen dafür nicht. Ein Versuch damit lag in echten Protokollen 30 bis 80 m daneben, weil in einer weiten Halle viele Richtungen passen. Meldet ein Handy mit Magnetsensor 5 s nichts, rät die App unterwegs zu einem Neustart. |
| Gyro-Drift | Der Abgleich zwischen Gyro und Norden folgt dem Kompass mit einer Zeitkonstante von rund 15 bis 30 s und den Wegstücken zwischen zwei WLAN-Fixes. In einem echten Protokoll lief der Gyro in sieben Minuten um 130 Grad weg. Mit dem früheren, minutenlangen Mittel lag die Richtung danach 80 Grad daneben. |
| Etagenwechsel | Sobald der Luftdruck die Hälfte der Höhe zur nächsten bekannten Treppe zeigt, wechselt die App Etage und Position. Bleibt eine Rolltreppe dazwischen kurz stehen, ist das keine Etage. Während der Fahrt zählen WLAN-Fixes nur auf der Etage, zu der es geht. Nennen sie mehrmals einen anderen Ort, nimmt die App die Treppe dort. Kommt die erste Position mitten in der Fahrt, gilt ihre Etage in der oberen Hälfte als Ziel und vorher als Start. |
| WLAN gegen Schritte | Widerspricht ein Fix den Schritten, zählt erst der zweite, und nur wenn er mit den Schritten dazwischen zum ersten passt. Sonst braucht es einen dritten. Auf einer anderen Etage je einen mehr. |
| Luftdruck | erkennt einen Etagenwechsel auf Treppe, Rolltreppe und Aufzug, falls das Handy einen Sensor hat. Die Etage wechselt auf halber Höhe, siehe «Etagenwechsel». Zu Ende ist die Fahrt erst, wenn die Höhe 2 s ruhig bleibt, weil die Sensoren um einige Dezimeter zittern. Bis zum Wechsel bewegt sich der Standort nicht waagrecht. Danach steht er am Ende der nächsten Treppe und bleibt dort, bis die Höhe ruhig ist. Dann zählen die Schritte der letzten 3.5 s nach, weil der Besucher in dieser Zeit schon weitergeht. Reicht eine Treppe über mehrere Etagen, gilt ihr Ende und nicht eine Etage dazwischen. Kommt nur eine in Frage, gilt er dort auf 9 m genau, auch wenn er vorher ungenau war. Mit 6 m verlor sich die App in 1 von 64 simulierten Läufen, weil man bis zur ruhigen Höhe schon weitergeht. Ist auch die nächste Treppe weiter weg, als der Kreis reicht, fehlt wohl die richtige im Plan, und der Standort bleibt ungenau. |
| WLAN-Scan | absoluter Fix über `POST /positioning/locate/`, beim Öffnen, beim Tippen auf den Standortknopf und in Bewegung höchstens alle 30 s. Android erlaubt im Vordergrund 4 Scans in 2 Minuten. Ohne Genauigkeit von c3nav gelten 15 m. Ohne Treffer wartet die App jedes Mal doppelt so lange, höchstens 5 Minuten. Ein Scan dauert im Median 3.3 s, c3nav 0.16 s. Kennt die App den Standort nicht, fragt sie c3nav darum schon während des Scans mit dem, was Android in den letzten 30 s gehört hat. Dieser Fix wird pro Sekunde Alter 1.3 m ungenauer. |
| WLAN RTT | Distanz zu den zehn lautesten Access Points, falls Handy und Access Point es können. Auch zu denen, die c3nav unter `suggested_peers` vorschlägt. Unterwegs misst die App zwischen zwei Scans alle 10 s neu, ohne Scan, weil Android das im Vordergrund nicht bremst. Das braucht mindestens drei Antworten, und der Fix zählt nur bis 10 m Ungenauigkeit. Nach 2 s ohne Messung geht es ohne Distanzen weiter. |
| Widerspruch | Wie oft ein Fix kommen muss, der nicht zu den Schritten passt, steht unter «WLAN gegen Schritte». Wer selber auf den Knopf tippt, bekommt ihn sofort. Sofort gilt er auch, wenn die App so lange zu war, dass die alte Position nichts mehr sagt (60 m ungenau, das sind gut zwei Minuten). |
| Filter | verwirft Sprünge, die niemand laufen kann, und mittelt den Rest. Der Kreis wächst mit jedem Schritt ohne Fix. Treppen und Rolltreppen gelten für ihn als begehbar, sonst liefe er dort in eine Wand. In der Simulation mit ruhigem Feld liegt der Fehler im Median bei 4.8 m und in 90% der Fälle unter 13.7 m, der Kreis ist in 4% der Fälle zu klein. Mit wechselnden Störungen in der Halle sind es 5.5 m, 17.7 m und 6%. Echte Läufe fehlen noch. |

**Stand der Schnittstelle am 27.12.**
- `locate` verlangt einen Schlüssel aus `GET /auth/session/`, mit `anonymous` gibt es HTTP 403. Die App holt ihn einmal pro Prozess und speichert ihn nicht.
- Unbekannte Access Points ergeben HTTP 200 ohne Position. `suggested_peers` ist leer, vermutlich kennt der Server noch keine Access Points mit RTT.
- Ob c3nav die Access Points des 40C3 kennt, ist nicht geprüft. Das zeigt erst ein Handy vor Ort.

**Stand der Schnittstelle am 26.12.**
- Leere Messung ergibt HTTP 200 ohne Position. Ein erfundener Access Point ergibt HTTP 500, ebenso `/positioning/locate-test/`. Ob echte Access Points funktionieren, ist nicht geprüft.
- Standorte der Access Points sind für Gäste gesperrt (HTTP 403). Eine eigene Berechnung auf dem Handy geht deshalb nicht.
- c3nav rechnet auf dem Server mit bis zu drei Quellen, zuerst RTT-Distanzen, dann Funkbaken mit bekannter Position, zuletzt ein Abdruck aus Signalstärken.
- RTT zählt bei c3nav erst ab drei Access Points mit Distanz und bekannter Position (`_pre_locate_range` in `locator.py`). Mit weniger mittelt der Server die Positionen der lautesten Access Points, und die Etage ist die des lautesten.
- **GSM:** Eine Zelle deckt ganze Hallen ab, und fürs Netz des Kongresses braucht es dessen SIM. **DECT:** Handys haben kein DECT-Funkteil. Beides scheidet aus.
- **Overlays:** Öffentlich ist genau eines, «ISDN Zugangspunkte» mit 6 Punkten. Für die Ortung nützt es nichts.
- **Orte lernen (experimentell, aus):** Setzt jemand seinen Standort selber, merkt sich die App die Access Points dort mit Signalstärke pro Band und RTT-Distanz. Klingt ein späterer Scan ähnlich, zählt dieser Ort samt Etage statt der Antwort von c3nav. Klingen zwei Orte gleich, gilt c3nav. Die Schwellen in `Fingerprints.kt` sind Startwerte. c3nav wird weiterhin gefragt, damit das Signalprotokoll beide Antworten vergleichen kann.
- **Selber lernen (Versuch, nur im Signalprotokoll):** Sind Schritte und c3nav beide auf 10 m genau, auf derselben Etage und einig, und gibt es eine Blickrichtung, merkt sich die App den Ort im Speicher. Bei jedem weiteren Scan schreibt sie als `trial`, wie weit dieses Wissen neben c3nav läge. Für den Standort zählt es nicht, und mit der App ist es weg. Erst wenn die Zahlen gut sind, soll es zählen.
- **Folge:** Korrektur von Hand und Schrittzähler kommen zuerst. WLAN und RTT verbessern das Ergebnis, die App hängt aber nicht davon ab.

**Begehbare Fläche als Filter:** Das Raster aus «Lokales Routing» sagt, wo man überhaupt laufen kann. Ein Partikelfilter verwirft Positionen, die durch Wände oder gesperrte Zonen führen. So korrigieren Schritte und Richtung ihren Fehler an jeder Ecke selber.

## Führung unterwegs

Drei Fragen muss der Screen ohne Nachdenken beantworten. Wohin drehe ich mich, wie weit noch, bin ich noch richtig.

**Losgehen**
- Nach «Los» vergleicht die App die Blickrichtung des Handys mit der Richtung der ersten Meter. Ab 35 Grad Unterschied steht «Dreh dich nach links», «Dreh dich nach rechts» oder «Dreh dich um». Stimmt die Richtung, vibriert das Handy kurz und die Distanz erscheint.
- Der Pfeil in der gelben Box zeigt immer relativ zum Handy, wohin es geht.
- Dazu steht ein Ort, den man sieht, zum Beispiel «Richtung DDoS Bar» oder «Zur Rolltreppe». Er liegt am Ende des geraden Wegstücks, höchstens 45 m voraus. Bars, Säle und Essen gehen vor Habitaten, WC und Assemblies. Der Ort ist auch auf der Karte beschriftet.
- Der sichtbare Ort ist die Rückfallebene. Bei unsicherem Kompass blendet die App den Drehhinweis aus und zeigt nur Ort und Karte.

**Plan und Norden**
- Der Hallenplan von c3nav ist gedreht. «Oben» zeigt in Richtung 36,9 Grad (`rotation` -40,94 Grad, UTM Zone 33, Meridiankonvergenz -4,02 Grad). Jede Kompassrichtung wird umgerechnet, die Missweisung kommt aus `GeomagneticField`. Ohne diese Korrektur zeigt jeder Pfeil 37 Grad falsch.
- Das Vorzeichen ist aus der Projektion gerechnet und muss vor Ort an einem bekannten Gang geprüft werden.
- Die Oberfläche spricht deshalb nicht von Norden, sondern von «Karte dreht mit» und «Karte steht fest».

**Karte drehen**
- Unterwegs dreht sich die Karte in Blickrichtung, du stehst im unteren Drittel und siehst mehr vom Weg vor dir. Beschriftungen bleiben waagrecht.
- Der Kompassknopf wechselt zwischen «dreht mit» und «steht fest». Die App merkt sich die Wahl. Ausserhalb der Navigation steht der Plan gerade, zwei Finger drehen frei, der Kompassknopf stellt zurück.
- Verschiebt man die Karte von Hand, folgt sie nicht mehr, bis man auf «Auf mich zentrieren» tippt.
- Die Drehung ist geglättet und reagiert nicht auf Zittern. Unter 3 Grad Änderung bleibt sie stehen. Bei reduzierter Bewegung im System steht sie fest.

**Blickrichtung bestimmen**
- Drehungen misst `TYPE_GAME_ROTATION_VECTOR`. Der Sensor nutzt kein Magnetfeld und wird deshalb von Stahl und Stromkabeln in der Halle nicht gestört, kennt aber Norden nicht.
- Den Bezug zum Plan liefert der Kompass, wenn die Feldstärke höchstens 25% vom erwarteten Wert (rund 49 µT) abweicht. Je besser Stärke und Neigung des Felds passen, desto mehr zählt eine Messung. Zwischen zwei guten Messungen führt der Game Rotation Vector die Richtung weiter.
- Die Laufrichtung entlang der Route dient nie als Bezug, sonst würde sich die App beim falschen Loslaufen selber bestätigen.
- Es gibt eine Ausnahme. Sagt der Kompass nichts, folgen die Schritte der Route mit 40 Grad Streuung, solange c3nav die Person in den letzten 90 s per WLAN gefunden hat. Ein falscher Start fällt dann bei der nächsten Ortung auf. Vorher blieb der Punkt in Hallen mit viel Stahl stehen, und nur der Kreis wuchs.
- Ohne guten Bezug seit 180 s oder ohne Sensor gilt die Richtung als unbekannt. Dann gibt es keinen Drehhinweis, die Karte steht fest, und in der gelben Box steht, dass der Pfeil zur Karte passt und nicht zur Blickrichtung.
- Hängt das Handy am Arm oder steckt es in der Tasche, zählt die Laufrichtung aus der Lage des Handys. Der Kompass lernt in dieser Zeit nichts dazu.

**Falsch gelaufen**
- **Zwei Positionen:** Die Rohschätzung kommt aus dem Filter und weiss nichts von der Route. Angezeigt wird der nächste Punkt auf der Route, solange die Rohschätzung höchstens 5 m daneben liegt. Die Abweichung misst immer die Rohschätzung.
- Neu gerechnet wird, wenn die Abweichung länger als 4 s grösser ist als 8 m und als das 1,4-Fache der Genauigkeit.
- Ab 25 m Genauigkeit rechnet die App nicht mehr von selbst neu. Liegt die Rohschätzung dann länger als 4 s mehr als 8 m daneben, fragt sie «Bist du noch hier?», ab 40 m immer. So schaltet sich das Rerouting nie still ab, und wer sauber auf dem Weg ist, wird nicht gestört.
- Findet das WLAN die Person nach einer Pause, ist «Bist du noch hier?» damit beantwortet.
- Findet die App von hier keinen Weg, fragt sie ebenfalls. Dann ist eher der Standort falsch.
- Der neue Weg kommt aus dem lokalen Routing, ohne Anfrage an c3nav. Die App vibriert und zeigt «Neuer Weg ab hier».
- Läuft man auf der Route zurück, kommt «Dreh dich um» statt eines neuen Wegs.
- **Etagenwechsel:** Bei Treppe, Rolltreppe und Aufzug steht in der gelben Box ein Knopf, zum Beispiel «Bin im 1. OG». Er setzt den Standort ans Ende der Verbindung. Ein paar Stufen innerhalb einer Etage sind kein eigener Schritt, die Anweisung sagt aber «mit ein paar Stufen». Mit Luftdrucksensor geschieht das von selbst, der Knopf bleibt. Er erscheint schon in der Nähe der Treppe, und ein gemeldeter Etagenwechsel gilt auch dann, wenn der Standort noch etwas davor oder schon dahinter liegt, weil Schritte nie genau sind. Die Grenze ist dieselbe wie neben dem Weg, also 8 m oder das 1.4-fache der Genauigkeit. Liegt er weiter weg, hat der Besucher eine andere Treppe genommen, und die App rechnet den Weg neu. Tippt man schon auf der Rolltreppe, zählt der Luftdrucksensor dieselbe Etage nicht noch einmal.
- Ohne Schrittsensor, ohne Berechtigung, ohne brauchbaren Kompass oder mit «Ich rolle oder mache kaum Schritte» heisst der Knopf auf jeder Etappe «Weiter».
- Auf den letzten Metern gibt es «Ich bin da», weil man das Ziel sieht, bevor die App sicher ist.
- Höchstens eine Neuberechnung alle 10 s. Danach bietet die App «Ich bin woanders» an, weil dann eher die Ortung falsch ist als der Weg.

Alle Schwellen sind Startwerte und werden vor Ort mit echten Läufen abgestimmt. Die Regeln liegen als reine Logik in `:core:model` und werden mit simulierten Läufen durch die echte Karte getestet, mit falschem Kompass und falscher Schrittlänge. Echte Läufe zeichnet das Signalprotokoll in den Einstellungen auf, eine Zeile JSON pro Messung, Ortung und Antwort von c3nav.

## Gehzeit und Ankunft

- Karte des Ziels und Navigation zeigen beides, die Dauer («5 min») und die Uhrzeit («Ankunft 23:41»). Listen zeigen nur die Dauer.
- Grundlage ist die Weglänge mal Gehtempo plus Zuschläge für Treppen, Rolltreppen und Aufzüge.
- Unterwegs passt die App das Tempo langsam an die gemessene Geschwindigkeit an. Stehenbleiben zählt nicht als langsames Gehen. Der Wert bleibt lokal und gilt für die nächsten Wege.
- Die angezeigte Ankunft ändert sich erst ab einer Minute Unterschied, damit sie nicht flackert.
- Gedränge kennt die App nicht. Die Zeit ist eine Schätzung und wird immer auf ganze Minuten aufgerundet.
- Kommt das Ziel aus Taktfahrplan mit Startzeit, steht dabei, ob es reicht («3 min vor Beginn» oder «2 min zu spät»).

## Ziele aus anderen Apps

Andere Apps öffnen ein Ziel über einen Intent. Die App zeigt danach die Zielkarte mit Gehzeit. Die Navigation startet erst mit «Los».

| Weg | Form | Wofür |
|---|---|---|
| c3nav-Link | `https://40c3.c3nav.de/l/<slug>/`, `/r/<start>/<ziel>/` | bestehende Links aus Wiki, Chat und Schedule-Apps |
| eigenes Schema | `congressnavi://to/<slug>` mit optional `from`, `free=1`, `start` (Epoch-Sekunden) | Taktfahrplan und eigene Integrationen, QR-Codes |
| Teilen | `ACTION_SEND` mit `text/plain`, erster c3nav-Link im Text zählt | Links aus Chats |

- `<slug>` ist alles, was c3nav als Ort kennt, also Slug, ID oder Koordinate `c:<etage>:<x>:<y>`. Die weiteren c3nav-Formen `/o/`, `/d/`, `/details/`, `/nearby/` und das angehängte `@etage,x,y,zoom` werden gelesen, `/embed/` ebenso. Alle übrigen Seiten (`/editor/`, `/account/`, `/access/` usw.) fängt der Intent-Filter nicht ab.
- **c3nav-Links gehören uns nicht.** Ohne `assetlinks.json` auf der Domain ist die App nicht verifiziert. Man muss sie einmal von Hand unter «Standardmässig öffnen» für die Domain eintragen, die App führt über `ACTION_APP_OPEN_BY_DEFAULT_SETTINGS` dorthin und erklärt die Schritte in den Einstellungen, mit den Namen aus AOSP. Pro Domain geht nur eine App. Wer die offizielle c3nav-App nutzt, muss sich entscheiden, deshalb fragt die App nie von sich aus danach.
- **Taktfahrplan** nutzt das eigene Schema mit `setPackage(...)` und fängt `ActivityNotFoundException` ab, dann öffnet es den c3nav-Link. So braucht es kein `<queries>` und keine Freischaltung.
- **Kein `geo:`**, sonst taucht die App bei jeder Adresse auf dem Handy in der Auswahl auf.
- **Standort teilen:** In der Box mit dem Standort gibt es ein Icon «Standort teilen». Das öffnet den Teilen-Dialog mit einem c3nav-Link auf die Koordinate (`/l/c:<etage>:<x>:<y>/`). Es ist eine Momentaufnahme, nur auf Tipp und ohne Server.
- Nach aussen teilt die App immer den normalen c3nav-Link. Der funktioniert auch bei Leuten ohne die App.

**Eingaben sind nicht vertrauenswürdig**
- Slug nur nach dem c3nav-Muster `[a-zA-Z0-9-_.:]+` und höchstens 100 Zeichen, alles andere wird verworfen. Zahlen werden auf den Kartenbereich begrenzt.
- Aufgelöst wird gegen die lokale Ortsliste. Die Prüfung bei c3nav läuft erst mit «Los», eine fremde App kann also keine Anfrage auslösen.
- Die Activity ist `singleTask`, neue Ziele kommen über `onNewIntent`. Es gibt nie zwei Instanzen.
- `from` und `free` gelten nur für diesen einen Weg und stehen sichtbar auf der Zielkarte.
- Unbekanntes Ziel öffnet die Suche mit dem Text als Vorgabe, kein leerer Screen.
- Ein Intent ändert keine Einstellungen, startet keine Ortung und keine Navigation und gibt den Standort nie zurück.
- Kommt ein Ziel während einer laufenden Navigation, fragt die App zuerst «Ziel wechseln?».

Quellen: [App Links prüfen](https://developer.android.com/training/app-links/verify-applinks), [Package Visibility](https://developer.android.com/training/package-visibility/use-cases).

## Lokales Routing

BRouter passt nicht, weil es Strassen- und Wegdaten aus OSM im Format rd5 braucht. Den Wegegraphen von c3nav gibt die API Gästen nicht heraus.

- **Raster:** Aus den Kacheln entsteht pro Etage ein Raster mit 0,5 m Zellen, begehbar oder nicht. Alle fünf Etagen brauchen zusammen rund 48 KB.
- **Volle Flächen:** Assemblies, Bars, Säle, Sessions und Essen kosten 2,5-mal so viel wie freie Wege. Die Route geht darum aussen herum, ausser das Ziel liegt darin.
- **Stufen auf der Etage:** Zellen auf gezeichneten Stufen sind teurer und bei «Ohne Treppen» gesperrt.
- **Verbindungen:** Treppen, Rolltreppen und Aufzüge samt Richtung stammen aus gespeicherten c3nav-Routen.
- **Suche:** Eine Flut vom Standort aus ergibt in einem Durchgang die Distanz zu jedem Ort. Im Prototyp (JavaScript, Container) rund 75 ms.
- **Vergleich mit c3nav am 26.12.:** 78 von 79 Vergleichsrouten des Prototyps gefunden, im Median 9% kürzer. 39 davon prüft heute ein Test. Bei 26 zufälligen Orten im Median 15% kürzer. In Halle A1 weicht es zwischen nahen Assemblies stark ab, dort läuft c3nav über die Hauptgänge.
- **Grenze:** Das Raster kennt keine verschlossenen Türen. 9 Orte, darunter 8 WCs, gelten bei c3nav als unerreichbar, lokal hätte man für mehrere davon einen Weg bekommen.
- **Regel:** c3nav entscheidet, ob ein Ort erreichbar ist. Das Kartenpaket bringt die Liste der 9 gesperrten Orte mit. Bei einer neueren Kartenversion gelten sie als wahrscheinlich zu, bis c3nav etwas anderes sagt. Die App schlägt sie nicht vor, man kann sie aber wählen. Beim Tipp auf «Los» prüft die App das Ziel einmal pro Optionen und Kartenversion.
- **Kein Standort in der Prüfung:** Die Anfrage beginnt immer am gleichen festen Ort (Eingang Mitte) und nicht dort, wo du bist. Das Ergebnis hängt damit nur vom Ziel ab.
- **Antworten:** Ein klares Nein von c3nav zeigt keinen Weg, bei Kategorien kommt der nächste Ort. Timeout, 429 und 5xx heissen «nicht geprüft», die Navigation startet trotzdem mit Hinweis. Die Prüfung blockiert «Los» höchstens 2 s. Kommt die Antwort später, behält die App sie und meldet ein Nein unterwegs.
- **Verbindungen:** Sie stammen aus 79 gespeicherten Routen, zum 3. OG kennt c3nav nur Aufzüge. Dazu kommt eine Treppe nach unten zum Eingang, die am 27.12. jemand gegangen ist. Sie führt nur hinaus, das ist vor Ort bestätigt. Das Skript meldet pro Etage, welche Verbindungen fehlen könnten.
- **Neuere Kartenversion:** Weicht die Version von c3nav vom Paket ab, gelten Wege als «nicht geprüft». Orte ohne begehbare Zelle im Umkreis von 12 m bekommen keinen Weg.
- **Einsatz:** Gehzeiten in Listen, Reihenfolge, Neuberechnung unterwegs und alles ohne Netz laufen lokal.
- **WC:** Die App schlägt ein normales WC vor und das barrierefreie nur bei «Ohne Treppen» oder über die eigene Kategorie.

## Last auf c3nav

| Anfrage | Regel |
|---|---|
| Kartenversion | beim Öffnen, höchstens alle 15 Minuten, von Hand höchstens jede Minute. 573 Bytes. |
| Orte | bei neuer Kartenversion höchstens alle 30 Minuten, sonst alle 6 Stunden, von Hand höchstens jede Minute, mit `If-None-Match`. 74 KB mit gzip, unverändert HTTP 304 ohne Inhalt (geprüft). |
| Kartenpaket | liegt in der APK, die App lädt keine Kacheln. Vor einer öffentlichen Verteilung braucht es das Einverständnis von c3nav. |
| Route | höchstens eine Prüfung pro Ziel, Optionen und Kartenversion. Alles andere rechnet das Handy. |
| Ortung | nur im Vordergrund und nur in Bewegung, höchstens alle 30 s |
| Fehler | Backoff pro Endpunkt, weil `locate` auf unbekannte Access Points mit 500 antwortet. Bei 429 und 5xx warten mit Backoff und Zufall, `Retry-After` beachten, auch nach einem Neustart der App. Nur «Unreachable location.» und «No route found.» heissen, dass ein Ort zu ist. Alles andere ist keine Antwort. Keine parallelen Wiederholungen. |

## Verbindung mit Taktfahrplan

- **Position:** Taktfahrplan darf die letzte Position und das Gehtempo lesen, damit es keine eigene Ortung braucht. So entschieden am 27.12., ohne Schalter und mit einem Satz in den Einstellungen.
- Es ist ein `ContentProvider` mit höchstens einer Zeile unter `content://app.congressnavi.position/current`. Spalten sind `level` (Kurzname wie im Link), `x`, `y`, `accuracy_m`, `measured_at` (Epoch-Millisekunden), `source` (`hand`, `steps` oder `wifi`) und `speed_mps`.
- Lesen darf nur, wer die Permission `app.congressnavi.permission.READ_POSITION` hat. Sie ist `signature|knownSigner` und kennt nur das Zertifikat von Taktfahrplan.
- Keine Zeile gibt es ohne Position oder wenn sie älter als 15 Minuten ist. Ohne Schritte zählt das Alter ab dem letzten Tipp. War die App länger als 30 s zu, zählt es ab dann, bis WLAN den Besucher findet oder er den Ort bestätigt, auch wenn die App inzwischen wieder Schritte zählt. `accuracy_m` ist der Kreis, den die App gerade zeigt. Er wächst mit den Schritten und beim Öffnen nach einer Pause, aber nicht, solange die App zu ist. Lesen startet keine Sensoren, und startet nur diese Frage den Prozess, gibt es keine Position. Öffnet jemand die App danach wieder, kommt sie aus dem Zustand zurück, den Android aufhebt, mit ihrem Alter und ihrer Herkunft.
- Taktfahrplan springt von einem Event direkt zum Ziel, über das eigene Schema aus «Ziele aus anderen Apps».
- Congress Navi öffnet bei Sälen, Session-Räumen und Assemblies mit mindestens fünf Events (feste Liste in `Program.kt`, Stand 27.12.) das Programm mit `taktfahrplan://room/<slug>` und `setPackage(...)`. Fehlt die App, bietet ein Dialog sie an. Die Abmachung steht in jenem Repo in `docs/congress-navi.md`.

## Berechtigungen und Privacy

| Berechtigung | Ab | Wann gefragt | Ohne sie |
|---|---|---|---|
| `INTERNET` | 0.1 | nie, normale Berechtigung | |
| `ACTIVITY_RECOGNITION` | 0.2 | beim ersten «Los» | «Weiter» von Hand |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | 0.6 | nie, normale Berechtigungen | |
| `ACCESS_COARSE_LOCATION` | 0.5 | beim ersten Tippen auf den Standortknopf oder auf «Standort erlauben» in den Einstellungen | keine Prüfung, ob du vor Ort bist |
| `ACCESS_FINE_LOCATION` | 0.6 | beim Einschalten der WLAN-Ortung | Standort von Hand |
| `NEARBY_WIFI_DEVICES` | 0.6 | zusammen mit dem Standort, nur für RTT | keine Distanzmessung |
| `ACCESS_NETWORK_STATE` | 0.6.1 | nie, normale Berechtigung. Sagt, ob das Netz getaktet ist. | |
| `REQUEST_INSTALL_PACKAGES` | 0.6.1 | beim Tippen auf «Aktualisieren», in den Einstellungen von Android | Update von Hand |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION` | 0.6.1 | nie, normale Berechtigung | Android fragt bei jedem Update |

- Vibriert wird über das haptische Feedback der View, das braucht keine Berechtigung.
- «Ungefährer Standort» reicht für WLAN-Scans nicht. Die App sagt das und bleibt beim Standort von Hand. Gleiches gilt bei ausgeschalteter Ortung im System.
- An c3nav gehen nur Access Points mit den SSIDs des Kongresses, keine privaten Hotspots. Das sind `40C3`, `40C3-open` und `40C3-legacy`, siehe [Netzwerkseite](https://events.ccc.de/congress/2026/infos/network/).
- **Bildschirm:** Während der Navigation bleibt er an. Es gibt keinen Service im Hintergrund, die App zählt also nur, solange sie offen ist. Das steht in den Einstellungen und in der Frage nach den Schritten. Kommt die App nach mehr als 30 s Pause zurück, fragt sie «Bist du noch hier?».
- **Aufzeichnung von Läufen** für die Abstimmung ist nicht gebaut. Sie käme nur in den Debug-Build.

c3nav sieht Anfragen für die Ortsliste und die Prüfung von Zielen, bei eingeschalteter Ortung auch die sichtbaren Access Points. Die App erklärt das in den Einstellungen, für die WLAN-Ortung vor dem ersten Mal. Auf dem Handy darf nur Taktfahrplan die letzte Position lesen. Der Standort geht nie an c3nav, ausser als Liste der Access Points bei eingeschalteter WLAN-Ortung. GitHub sieht bei der Suche nach Updates die IP-Adresse und die Version der App, das lässt sich ausschalten. Kein Tracking, kein Verlauf der Position, keine Logs mit Orten.

## Accessibility

Jeder Flow geht ohne Karte, ohne Ton, ohne zwei Finger und ohne Schritte.

| Wer | Was die App tut |
|---|---|
| Blind | Alles hat einen Namen, eine Rolle und einen Zustand. Der Pfeil kommt als Wort («Nach links»), sobald er 0.7 s in eine neue Richtung zeigt. Beim Standort gibt es statt «Was siehst du?» auch eigene, letzte und bekannte Orte. Treffer, Meldungen und Etappen sagt TalkBack von selbst. |
| Sehschwach | Schrift bis 200%, auch auf der Karte. «Einfache Schrift» statt Pixelfont, fette Schrift des Systems gilt auch für die Karte. Kontrast mindestens 4.5 für Text und 3 für Linien, von einem Test geprüft. |
| Rollstuhl, Rollator | «Ich rolle oder mache kaum Schritte» schaltet auf «Weiter» von Hand. «Immer ohne Treppen» gilt für alle Wege, das barrierefreie WC sucht immer so. |
| Motorik | Touch-Flächen ab 48 dp, Zoomen mit einem Finger oder Knöpfen, volle Bedienung mit Tastatur und Schaltern samt sichtbarem Fokus. |
| Kognition | Eine Anweisung auf einmal. Wichtige Meldungen bleiben, bis man sie schliesst, die anderen so lange, wie es in Android eingestellt ist. |
| Schwindel | Mit reduzierter Bewegung springt die Karte statt zu gleiten und dreht nicht mit. |

**Bekannte Grenzen:** Die Namen und die Lage von Rampen, Schwellen und Türbreiten fehlen in den Daten. TalkBack, Tastatur und Rollstuhl hat noch niemand auf einem echten Gerät und vor Ort geprüft, ebenso die Glastreppe beim Eingang Mitte.

## Sprachen

- Englisch, Deutsch, Spanisch, Französisch, Italienisch, Niederländisch, Polnisch, Rumänisch, Russisch und Ukrainisch. Es gilt die Sprache des Systems oder die Wahl pro App in Android.
- Ortsnamen gibt c3nav nur auf Deutsch und Englisch. Alle anderen Sprachen zeigen die englischen.
- Jersey 10 kennt kein Kyrillisch. Russisch und Ukrainisch bekommen für Titel Handjet, das aussieht wie ein Pixelfont.
- Die Suche ignoriert Akzente.
- Die Übersetzungen hat keine Person mit dieser Muttersprache gegengelesen.
- Lint bricht den Build ab, wenn in einer Sprache ein Text oder ein Platzhalter fehlt.

## Layout, Tests

- Compact zuerst. Ab 840 dp Breite, im Querformat ab 600 dp, steht das Sheet neben der Karte. Schmaler bliebe für die Karte zu wenig Platz.
- Kartengeometrie, Router, Führung, Link-Parser, Suche und Etappen als JVM-Tests gegen echte Antworten. Screens mit Roborazzi hell, dunkel, breit und mit Schrift 200%, dazu in sechs weiteren Sprachen auf 360 dp Breite. Jeder Screenshot läuft durch das Accessibility Test Framework.
- Drehen, Pinch-Gefühl, Vibration und Ortung lassen sich nur auf einem echten Gerät prüfen.

## Risiken

- **Haltung von c3nav zu AI:** Die `AGENTS.md` im c3nav-Repo untersagt AI-Tools jede Arbeit am Projekt. Vor einer Veröffentlichung mit dem Team reden.
- **Lizenz der Kartendaten** ist ungeklärt, wie schon bei Taktfahrplan.
- **Last:** Die App soll c3nav nicht stärker belasten als die Website. Kacheln lädt sie keine, Orte höchstens alle 30 Minuten und nur bei einer neuen Kartenversion.
- **Marke:** Farben, Muster und Figuren im Styleguide sind CC0, die Fonts haben eigene Lizenzen. Die App sagt klar, dass sie inoffiziell ist.
- **API kann sich ändern.** Unbekannte Felder werden ignoriert, unbekannte Ortstypen trotzdem angezeigt.

## Geprüfte Ansätze

| Frage | Varianten | Entscheid |
|---|---|---|
| Karte | Kacheln umfärben, Vektorpaket, MapLibre mit eigenem Stil | Vektorpaket. Scharf in jeder Drehung, ohne Netz, keine Last. Kacheln verpixeln beim Drehen, MapLibre bringt eine grosse native Bibliothek für fünf Etagen. |
| Routing | c3nav pro Anfrage, BRouter, eigenes Raster | Eigenes Raster. Schnell genug für Rerouting und ohne Netz. c3nav prüft nur die Erreichbarkeit. |
| Ortung | nur WLAN über c3nav, nur Schritte, Partikelfilter mit allen Quellen | Partikelfilter. Er läuft auch, wenn eine Quelle fehlt. |

## Varianten

| Variante | Unterschied | Link |
|---|---|---|
| A Congress | 40C3 Styleguide, Standort oben, acht Kategorien, Etappenleiste, Ortsdetail vor der Route | https://claude.ai/artifact/Vo5WYGqmwkkVTszzhVkmmY |
| B Einfach | gleicher Look, nur Wählen, Los, Folgen | https://claude.ai/artifact/ENoUx3dgpTj4kaJuqe8czy |
| D Mix | gewählt, Ablauf von B mit Übersicht aus A, vier Knöpfe konfigurierbar | https://claude.ai/artifact/GAQVu8Ahi8kdkCMzRVUe8L |
| C Material Expressive | Ablauf von B, Farbschema `SchemeExpressive` aus `#75B54B`, runde Formen, ruhige Karte | https://claude.ai/artifact/BABRr4U7Yr4Haj9xcVzz7L |

Gebaut wird D. Der Abschnitt «Bedienung» beschreibt sie.
