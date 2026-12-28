# Kartenpaket

Die App bringt ihre Karte mit. `build_pack.py` baut aus Bildern und Exporten von c3nav die drei Dateien in `core/data/src/commonMain/resources/app/congressnavi/core/data/`. Der Stand im Repo ist vom 28. Dezember 2026.

## Eingaben

Alle liegen in einem Arbeitsordner ausserhalb des Repos.

| Datei | Quelle |
|---|---|
| `floor-2.webp`, `floor-214.webp` | Kacheln von c3nav ohne Beschriftung, Zoom 3, zusammengesetzt auf 8 Pixel pro Meter |
| `floor-213.png`, `floor-215.png`, `floor-216.png` | dasselbe. Wo es in diesem Stockwerk keine Räume gibt, reicht Zoom 1, auf 8 Pixel pro Meter vergrössert |
| `levels.json` | `GET /api/v2/mapdata/levels/` |
| `spaces.json` | `GET /api/v2/mapdata/spaces/` |
| `stairs.json` | `GET /api/v2/mapdata/stairs/` mit Geometrie |
| `updates.json` | `GET /api/v2/updates/fetch/` |
| `locations-de.json`, `locations-en.json` | `GET /api/v2/map/locations/` mit `Accept-Language: de` und `en` |

Alle Bilder zeigen denselben Ausschnitt, x von 98 bis 765 Meter und y von 126 bis 440 Meter. Oben im Bild ist y = 440.

Die Kacheln und Exporte lädt man einmal und langsam. c3nav wird von Freiwilligen betrieben.

## Bauen

```sh
python3 -m venv venv && venv/bin/pip install numpy opencv-python-headless
venv/bin/python tools/map/build_pack.py ARBEITSORDNER
./gradlew :core:data:jvmTest
```

Die Tests gehen danach alle Orte ab und vergleichen Wege mit 39 Antworten von c3nav.

## Obere Stockwerke

c3nav zeigt in den oberen Stockwerken durch jede Lücke die unteren, nur dunkler. Das Script behält dort deshalb nur helle Räume. Der Rest des Gebäudes gilt als geschlossen, und sein Umriss kommt aus `floor-214.webp`.

## Flecken zwischen Stuhlreihen

In den schmalen Lücken zwischen Stühlen und Tischen mischen sich die Farben der Bilder. Das sieht für das Script wie eine geschlossene Fläche aus. `rows.py` entfernt solche Flecken und die Löcher, die sie in Säle und Assemblies reissen. `build_pack.py` ruft es auf, es läuft aber auch allein auf dem fertigen Paket und braucht dann keine Bilder.

## Was von Hand im Script steht

`DOORS` öffnet Durchgänge, die auf den Bildern wie Wände aussehen. Sie stammen aus Routen von c3nav.

## Fehlende Treppen und Rolltreppen

```sh
python3 tools/map/missing_links.py ARBEITSORDNER
```

Das listet Treppen und Rolltreppen auf, die c3nav zwischen zwei Stockwerken zeichnet, über die im Paket aber keine Verbindung führt. Es braucht `levels.json`, `spaces.json`, `stairs.json` und `obstacles.json` (`GET /api/v2/mapdata/obstacles/`), die letzten zwei mit Geometrie. Die Zeichnung sagt nichts über die Richtung einer Rolltreppe und ob etwas offen ist. In `links` kommt eine Verbindung deshalb erst, wenn jemand vor Ort nachgeschaut hat. Treppen, die c3nav als Teil eines Stockwerks zeichnet, findet das Script nicht.

## Was das Script nicht anfasst

Diese Teile von `map-pack.json` bleiben, wie sie sind, und lassen sich von Hand ändern.

- `links` sind Treppen, Rolltreppen und Aufzüge mit Anfang, Ende und Länge in Metern. Sie stammen aus Antworten von `POST /api/v2/routing/route/`. Mit `oneWay` führen sie nur von `from` nach `to`. Die Treppe vom 3. OG ins EG stammt von einem Gang vor Ort, c3nav zeichnet sie als «A4 fire escape 3», führt aber nicht darüber. Dasselbe gilt für drei Rolltreppen, in Halle B1 vom 1. OG ins EG, in Halle B2 vom EG ins 1. OG und von Halle A4 1. OG hinunter ins EG. Die übrigen Rolltreppen in den B-Hallen sind nur gezeichnet, dort ist die Richtung unbekannt.
- `oneWays` sind Türen, durch die man nur in eine Richtung gehen darf, als Linie. Wer von `from` nach `to` schaut, darf sie nur von rechts nach links überqueren. Die Türen zwischen Halle B7 und dem Hof stammen von Leuten vor Ort, seit dem 28. Dezember führt auch c3nav nur noch hinaus. Der Messeschnellweg führt seit dann bei c3nav nur noch hinein nach B7. Er hat an jedem Ende eine Linie, damit auch niemand von B7 her hineinläuft.
- `closed` sind Orte, zu denen c3nav am 28. Dezember keinen Weg kannte.
- `open` sind Orte, zu denen nur dieses Paket einen Weg kennt. Bei ihnen fragt die App c3nav nicht, denn dort käme ein Nein. Zum VOC Helpdesk über Halle B7 zeichnet c3nav Treppe und Türen, führt aber nicht hin. Die Länge der Treppe ist aus der Zeichnung geschätzt, und vor Ort hat noch niemand nachgeschaut.
- `obstacles` sind Tische und Regale mit ihrer Höhe aus `GET /api/v2/mapdata/obstacles/`.

## Watching c3nav

`python3 tools/map/route_watch.py WORK` tells what changed on the ways between the lecture halls and the entrances, both ways. It only asks for more than the version if that changed, then some 50 requests in 80 seconds. It never changes the pack. Somebody has to look at the place first.
