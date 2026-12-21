# Bus Arrivals changelog

Newest first. Each "## version" section is used for that version's GitHub release notes
and for "What's new" on the app's About tab, so write it for people, not for developers.
The "> " line under each heading is a short summary; What's new shows only that for older releases.

## 2.6.0
> Share a stop, arrange your favourites, and see saved times offline
- Share a stop: the new button beside the star sends its name and a link that opens it, in the web app or in the Android app.
- Favourites has an "Edit" button: put your stops in your own order, and give stops and buses your own names, such as Home or To work. The real name stays underneath, and buses still list the next one first.
- Undoing a removed favourite puts it back where it was.
- Without a connection, a stop you've opened before shows its last times, even after the app was closed, and says when they're from.
- Fixed: a stop both companies share, opened from Favourites, was marked as only one company's.

## 2.5.0
> Honest times when offline, and a clearer stop page
- Without a connection, a bus that has already gone no longer stays on screen as "Due", and the page says when its times are from. It no longer says "Live" over old times, or "showing last times" when there are none.
- If a stop's times can't be loaded, there's a "Try again" button. Favourites also says when its times couldn't be refreshed.
- A stop's page is more compact, so its buses start higher up. "即將到站" no longer squeezes out where the bus is going.
- The dark map keeps its real colours: parks are green, not purple. The "Google Maps" button on small maps is easier to tap.
- The "Going to" filter keeps working when KMB's and Citybus's stops start being shown as one while you use it.
- Going back from a bus, a route or another tab returns you to where you were in the list, not to the top.

## 2.4.2
> Updates no longer interrupt you
- Fixed: an automatic update could close the app while you were using it, or stop a bus alert you had set. Updates now wait until the app is closed and no alert is running.

## 2.4.1
> Smoother automatic updates
- From Android 12 most updates now install in the background with no tap at all, and a notification tells you which version you're now on.
- A downloaded update is checked against Bus Arrivals' own signing key before it's installed.

## 2.4.0
> Open a stop in Google Maps
- A stop's map has a new "Google Maps" button beside "Open map": it shows the stop in the Google Maps app if you have it, or on the Google Maps website, ready for directions or Street View. "Open map" still opens the app's own map. Stops on a bus's route have it too.

## 2.3.0
> Find buses going your way
- On a stop's page, type where you're going ("Central", "中環") in the new "Going to" box to see only the buses from that stop that pass a stop with that name later on. Each one says which stop it reaches and in how many stops.
- A bus whose route couldn't be loaded is still matched by where it ends, and the page says so.

## 2.2.0
> KMB and Citybus stops at the same spot are now one stop
- About 1,200 stops where KMB and Citybus buses stop at the same place, such as Aberdeen Street on Caine Road, now show as one stop with both companies' buses, instead of two stops a few metres apart. Its dot on the map is half red, half yellow.
- Stops on opposite sides of the road stay separate, because their buses go different ways.
- On routes both companies run, the stop's buses from both companies are one row. Favourites and alerts you set before keep working.
- Searching either company's name for a shared stop finds it.
- A route's note no longer says "KMB Cycle" when Citybus has its own buses with times.

## 2.1.0
> Routes run by both KMB and Citybus show both companies' buses
- On routes the two companies run together, such as 619, 116 and 101, the times now include both companies' buses, soonest first, on the Bus stop and Favourites tabs, the bus page and the widget. In the app each time is marked with a red (KMB) or yellow (Citybus) dot, and the bus page tags each of the next arrivals KMB or CTB.
- An arrival alert can follow either company's bus.
- The route line on the bus page still follows the company you opened; a note says the other company's buses are in the times above.

## 2.0.6
> KMB stop names no longer in capitals
- KMB stops and destinations now read like Citybus ones: "Hill Road" rather than "HILL ROAD". Abbreviations such as MTR, BBI and HK stay as they are.

## 2.0.5
> Problems are easier to spot
- When live bus times can't load, or you're offline, the status at the top shows a red ✕ instead of just a red dot.
- When only some times are working, or they haven't been checked lately, it shows an amber !.

## 2.0.4
> Updates no longer get stuck on "Downloading 100%"
- If Android paused the app while it was downloading an update in the background, the About tab could show "Downloading 100%" until you closed the app. The download now finishes on its own and goes on to install.
- If the install prompt went to a notification and you open the app instead, the prompt now appears straight away rather than waiting on "Installing…".

## 2.0.3
> Send feedback from the About tab
- About → Send feedback lets you report a problem or suggest an idea. Your email app opens with your message, ready to send, along with the app version, phone model and Android version so we can look into it. You see everything before it's sent.

## 2.0.2
> The Routes tab opens instantly
- The Routes tab opens as quickly as the others. Sorting the route list used to hold up the screen for about half a second each time you opened it.

## 2.0.1
> Placeholder rows while loading; one style for messages
- While a stop's arrivals, the route list or a route's stops are loading, you now see grey placeholder rows in their shape instead of "Loading…".
- Messages such as "Allow notifications to get arrival alerts" now appear in the same bar at the bottom as the favourite messages, instead of a separate pop-up.

## 2.0.0
> A new look, 繁體中文, and a much smaller download
- A bar along the bottom (or down the side in landscape) takes you between Home, Bus stop, Routes, Favourites and About.
- The app's own text is now in Traditional Chinese too. It follows your phone's language, or pick one under About → App language.
- Pull down to refresh a stop, a bus or your favourites. Arrival minutes roll over as they count down, and screens slide and fade between each other.
- Adding or removing a favourite shows a message with Undo.
- In landscape, Home puts the list of stops beside the map.
- No more location prompt the moment the app opens: Home offers it when it's useful, and the app works fine without it.
- If you open the app offline for the first time, it now loads the bus stops by itself once you're back online.
- The download is about 3.5 MB instead of 15 MB.
- A privacy page (linked from About) lists everything the app sends over the network. There are still no accounts, ads or tracking.

## 1.11.1
> A shorter What's new
- What's new on the About tab is shorter: this version in full, then a one-line summary of each of the three before it, with a link to every release.

## 1.11.0
> Live arrival status on Home; stop list age moves to About
- Under the greeting, Home now tells you whether live arrival times are up to date. It checks both companies every 30 seconds while Home is open, and says so if KMB or Citybus isn't answering or you're offline.
- When the list of bus stops was last updated is now on the About tab, under Data.

## 1.10.0
> A greeting on Home
- Home now greets you (good morning, afternoon or evening) and shows when the list of bus stops was last updated, under the number of stops.

## 1.9.2
> Lighter return to the app; a rare stop-list fix
- Coming back to the app is lighter: checking whether the list of bus stops needs updating no longer reads the whole list from storage each time.
- Fixed a rare case where two stop-list updates at once could leave the app without KMB stops until the next day's update.

## 1.9.1
> Stop list stays current while the app is open
- The list of bus stops now also updates when you come back to the app, not only when it starts, so it keeps up with the daily list even if the app stays open for days.

## 1.9.0
> Tap a stop on a bus's route to see its map
- On a bus's page, tap any stop on the route to see where it is: a small map opens right under it (tap the stop again to close it, or the map to open the full map there).

## 1.8.0
> Stop map on a bus's page
- The small stop map is now on a bus's page too, so tapping a stop anywhere (on a route in the Routes tab, or from Favourites) shows where it is. Tap the map to open the full map there.

## 1.7.0
> A small map on each stop's page
- A stop's page now has a small map showing exactly where the stop is. Tap it to open the full map there, with the stop marked by a large pin.

## 1.6.0
> Search stops by name
- The Routes tab's search now finds bus stops by name too, in English or Chinese. "Peking Rd" finds Peking Road; the nearest stops come first. Tap a stop to see its buses, or touch and hold to add it to favourites.

## 1.5.0
> Stop names in English and Chinese together
- Stop names in both languages: on the About tab, choose "Both 兩者" to see each stop name and destination in English with the Chinese underneath. The map's own labels stay in English.

## 1.4.0
> Arrival alerts, a home-screen widget, merged duplicate stops
- Arrival alerts: on a bus's page, tap the bell and choose 2, 5, 10 or 15 minutes. You get a notification when that bus is that close, even with the app closed. Cancel any time from the page or the notification.
- Home-screen widget: your favourite buses with their next times, soonest first. It refreshes every 15 minutes, has its own refresh button, and tapping a bus opens its page.
- Stops listed twice by KMB at the same spot are now one stop showing all of its buses (about 1,000 fewer duplicates on the map and in the nearest list). Favourites saved on a duplicate move over automatically.
- Fixed: opening Favourites straight after starting the app could show "Loading" for up to 30 seconds.

## 1.3.0
> Routes tab
- New Routes tab: search any KMB / LWB or Citybus route by number, filter by company, and see its stops in order. Tap a stop for that bus's arrivals there; "Other direction" flips the route.
- Touch and hold a stop on a bus's route, or in the Routes tab, to add it to your favourite stops. Favourite stops are marked with a star.

## 1.2.0
> A page for each bus
- Tap a bus to open its own page: the next three arrivals at your stop, then the whole route. Stops the bus has already passed are greyed out and folded away, the bus is shown where it is now, and stops still to come have their times (for Citybus, up to a few stops after yours). Works from the Bus stop tab and from Favourites.

## 1.1.0
> Faster first start
- Faster first start: the full list of bus stops now comes as one small daily download, so Citybus stops appear straight away instead of after about a minute. If that download isn't available, the app builds the list itself as before.

## 1.0.0
> First release
- Home: a map of the bus stops around you, on the Lands Department's map, with the nearest stops listed underneath. Tap a stop for its next buses; touch and hold to add it to favourites.
- Bus stop: the stop's name and every route's next arrival, soonest first, refreshed every 30 seconds. Sort by route instead if you prefer.
- Favourites: your saved stops and buses, with their next times.
- KMB, Long Win and Citybus, live from the government's open data (DATA.GOV.HK).
- Stop names in English or Traditional Chinese.
- Updates itself from GitHub releases.
