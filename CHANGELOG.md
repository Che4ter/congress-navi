# Changelog

## 0.13.7 (2026-12-29)

- On an escalator next to an elevator, the app no longer shows the top floor for a moment.
- Starred and recent assemblies stay in your lists when c3nav gives them a new number. Lost stars come back.

## 0.13.6 (2026-12-28)

- If Wi-Fi hears another floor but the air pressure did not change, you stay on your floor on the map.

## 0.13.5 (2026-12-28)

- If your steps seem to lead the wrong way, the app believes Wi-Fi earlier.
- Going from outside into a hall, for example Hall A4, no longer sends you to a floor that is not there.
- The file name of a shared signal log begins with the date and time when you shared it.

## 0.13.4 (2026-12-28)

- The app leads to the VOC Helpdesk, up the stairs in Hall B7. c3nav only draws these stairs, so tell us if they are closed.
- The new accessible restroom on level 1 of Hall B3 is on the map. Nobody knows the way there yet, so the app says that there is none.
- The app notices that you have arrived when the destination is right behind an elevator or stairs. Before, it kept looking for a new way.

## 0.13.3 (2026-12-28)

- The glass hallway to Hall B7 only leads in, as c3nav has it since the second day. The way out goes through the yard.
- The app no longer learns places. The experiment hardly ever recognised one. What it stored is deleted when you open the app.
- After a single error of c3nav, Wi-Fi positioning tries again after 10 to 15 seconds instead of 30 to 45. If c3nav is overloaded, the long pause stays.

## 0.13.2 (2026-12-27)

- On stairs and escalators your position waits at their end until you get there. Before it was already some metres ahead.
- On stairs up to level 1 the app shows level 1 from halfway on. Before it showed the mezzanine until you were up.
- If you take stairs that are not on the way, the app finds a new way at once. Before the instruction could already go on behind the right ones.
- After a break a position stays old for Taktfahrplan until Wi-Fi finds you or you confirm the place. Before it counted as new once the app was open again.

## 0.13.1 (2026-12-27)

- The map has two more escalators that c3nav does not use, up in Hall B2 and down in Hall A4.
- If Wi-Fi hears during a ride that you are on other stairs, the app moves you there.
- If you ask for your position on an escalator, the rest of the ride no longer counts as another floor.
- A position that comes back with the app after Android closed it keeps its age until you open the app again.

## 0.13.0 (2026-12-27)

- Ways lead along the aisles instead of through assemblies, bars and halls, unless the target is in there.
- A flag at the edge of the map points to the target, and its name is at the bottom of the screen.
- On stairs and escalators the floor changes halfway and not only at the end.
- The compass keeps up if the gyroscope of the phone drifts. Before, the direction could be off by 80 degrees until a restart of the app.
- Wi-Fi no longer moves you while you ride an escalator, and two answers that contradict each other do not count.
- If you take other stairs than the way says, the app stays with you.
- The map has the escalator down in Hall B1, which c3nav does not use.
- The signal log also has the way that the app shows.

## 0.12.0 (2026-12-27)

- The map has the new rooms above Hall B3 with the quiet room and toilets. The elevator leads there.
- The app asks for new places when c3nav has a new map, at most every half an hour. Before it waited six hours.
- Only places that are newer than the map in the app say so, and a button opens them in c3nav. Before every way had this warning.
- The name of the c3lounge shows from far away, like the lecture halls.
- Without a compass the app finds out where you look from your steps and Wi-Fi, once you walked some 40 metres.
- If the compass of the phone is silent, the app says that a restart may help.

## 0.11.0 (2026-12-27)

- The app shows roughly where you are at once if Android heard the Wi-Fi of the congress shortly before. The exact search follows.
- On the way it measures the distance to access points between two scans, so the position is right more often.
- There is a staircase from the third floor down to the entrance. The app only knew the elevators there.
- The compass can also use the raw magnetic field. The signal log tells which sensors the phone has and which stay quiet.
- After stairs, an escalator or an elevator the app knows better where you are.
- Assemblies with their own program have the button for the schedule too.
- What is new in an update opens with a tap. Before it was cut after two lines.
- The signal log also tries out whether the app could learn places by itself.

## 0.10.0 (2026-12-27)

- When you open the app after a while in another place, it takes the position from Wi-Fi at once. Before it kept the old one.
- “Search now” no longer claims that you have the newest version when it could not find out.
- Searching for a hall shows the hall before the spots that you saved in it.
- In landscape the map has the whole height. The instruction moved to the column on the left.
- A place asks “Where are you?” if the app does not know. Now it can also find you from there, and then shows the way.
- The instruction on the way is smaller and leaves more of the map visible.
- The direction works on phones without a ready-made compass sensor, such as the Pixel 10 Pro. The app now works it out from the magnetic field itself.
- Walls on the upper floors are thin and straight.
- A category always shows its places. Before, the app asked where you are if it was not sure.
- Halls and session rooms have a button that opens their schedule in Taktfahrplan.

## 0.9.0 (2026-12-27)

- Give a saved spot a name of your own. The app suggests one, and the pencil in its card changes it later. The search finds it too.
- The map marks the spot that you opened.

## 0.8.0 (2026-12-27)

- The app looks for updates every 15 minutes at most when you open it. “Search now” in the settings looks right away.
- Hold any spot on the map to open it. The star saves it to your favorites, as it does for places.

## 0.7.0 (2026-12-27)

- Experimental, off by default: the app learns places. Say where you are with “Wrong?”, and it recognises that place and its floor by Wi-Fi the next time. You find it in the settings.

## 0.6.3 (2026-12-27)

- If you search for a place on another floor, the map switches to that floor.
- Recording signals goes on until you turn it off, even if you close the app in between or share the log.
- When Android needs a break between Wi-Fi scans, a tap on the message explains how to turn that off.

## 0.6.2 (2026-12-27)

- The location button shows an animation while the app looks for you.
- The name of a stage no longer disappears when you stand in the middle of it.
- The settings explain step by step how shared positions open right in the app.

## 0.6.1 (2026-12-27)

- The app tells you on the start screen when there is a new version, and installs it if you want. Android asks you once to allow that.
- For this it asks github.com when you open it, usually once an hour at most. You can turn it off in the settings.

- The way to distribute and fork goes around the building. The doors to the yard only let people out.
- The way back to the entrance uses the escalators down. They were missing, which cost about 80 metres.
- On the way your position moves on even without a compass, as long as Wi-Fi finds you.
- Wi-Fi looks for you every 30 seconds on the way, even after a miss. If you turn off “Wi-Fi scan throttling” in the developer options of Android, it is every 10 seconds.
- If Wi-Fi finds you after a break, the app no longer asks whether you are still here.
- The box with your position has a button to share it. It was hidden behind “Wrong?”.
- The map has no more dark spots between rows of chairs and tables.
- The settings can record a signal log, to help improve the positioning. It stays on your phone until you share it.

## 0.6.0 (2026-12-27)

- The app can find you by Wi-Fi. Tap the location button and agree. It sends c3nav the access points of the congress that your phone hears, and c3nav works out where you are.
- After that it looks again when you open the app, and every 30 seconds at most while you walk. You can turn it off in the settings.
- Phones and access points that support Wi-Fi RTT also measure the distance.
- If c3nav does not know the access points around you, the app says so and you pick the place by hand as before.

## 0.5.1 (2026-12-27)

- The location button is back and always there. It shows your position, or asks where you are.
- The location button asks for the approximate location, to tell you if you are not at the congress.
- The start screen has a button for the settings.
- Stages and session areas show up earlier on the map, names of assemblies only when you zoom in.

## 0.5.0 (2026-12-27)

- New signing key. Uninstall the old version first, favourites and settings are lost.
- If you allow it in the settings, the app checks with your approximate location whether you are at the congress. If not, it forgets your position.

## 0.4.0 (2026-12-27)

- The mezzanine is no longer one big wall, and tables of the ground floor no longer show up on the first floor.
- "I'm not at the congress" deletes your position. It is also forgotten after 15 minutes in the background.
- The button that centres the map no longer looks as if it could locate you.
- Taktfahrplan may read your last position.

## 0.3.0 (2026-12-27)

- Ten languages.
- Better with TalkBack, a keyboard, large text and wheels.
- Zoom buttons and a simple font.

## 0.2.0 (2026-12-27)

- Navigation that turns the map, counts steps and finds a new way when you leave the route.

## 0.1.0 (2026-12-26)

- Map, search, walking times and links from c3nav.
