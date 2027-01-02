<p align="center">
  <img src="docs/readme/en/hero.svg" width="900" alt="MetroWin Launcher: the Windows Phone Start screen, on Android">
</p>

<p align="center">
  <b>The Windows Phone Start screen, on Android.</b><br>
  Flat live tiles that flip with real content, an alphabetical app list, an Action Center, and a Metro lock screen.<br>
  Free software. No ads, no analytics, no Google services required.
</p>

<p align="center">
  <a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/developerkenshi-coder/MetroWinLauncher?label=release&style=flat-square&labelColor=1f1f1f&color=1ba1e2"></a>
  <a href="LICENSE"><img alt="License: GPL-3.0-or-later" src="https://img.shields.io/badge/license-GPL--3.0--or--later-d80073?style=flat-square&labelColor=1f1f1f"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-a4c400?style=flat-square&labelColor=1f1f1f">
  <a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/developerkenshi-coder/MetroWinLauncher/total?style=flat-square&labelColor=1f1f1f&color=fa6800"></a>
</p>

<p align="center"><b>English</b> · <a href="README.it.md">Italiano</a></p>

<p align="center">
<a href="#start-screen"><img src="docs/readme/en/tile-start.svg" width="312" height="156" alt="start screen"></a><a href="#live-tiles"><img src="docs/readme/en/tile-live.svg" width="156" height="156" alt="live tiles"></a><a href="#app-list-and-search"><img src="docs/readme/en/tile-apps.svg" width="156" height="156" alt="apps &amp; search"></a><br>
<a href="#action-center-and-notifications"><img src="docs/readme/en/tile-action.svg" width="156" height="156" alt="action center"></a><a href="#lock-screen-voice-and-gestures"><img src="docs/readme/en/tile-lock.svg" width="156" height="156" alt="lock screen"></a><a href="#looks-and-colors"><img src="docs/readme/en/tile-looks.svg" width="312" height="156" alt="looks &amp; colors"></a><br>
<a href="#apps-built-in"><img src="docs/readme/en/tile-builtin.svg" width="312" height="156" alt="apps built in"></a><a href="#lock-screen-voice-and-gestures"><img src="docs/readme/en/tile-gestures.svg" width="156" height="156" alt="voice &amp; gestures"></a><a href="#backup-profiles-and-accessibility"><img src="docs/readme/en/tile-backup.svg" width="156" height="156" alt="backup"></a><br>
<a href="docs/DOCUMENTAZIONE.md#le-impostazioni-categoria-per-categoria"><img src="docs/readme/en/tile-settings.svg" width="156" height="156" alt="settings"></a><a href="#for-app-developers-your-own-tile-on-start"><img src="docs/readme/en/tile-developers.svg" width="156" height="156" alt="for developers"></a><a href="#build-from-source"><img src="docs/readme/en/tile-build.svg" width="312" height="156" alt="build from source"></a><br>
<a href="#privacy-and-permissions"><img src="docs/readme/en/tile-privacy.svg" width="312" height="156" alt="privacy"></a><a href="CHANGELOG.md"><img src="docs/readme/en/tile-changelog.svg" width="156" height="156" alt="changelog"></a><a href="#documentation"><img src="docs/readme/en/tile-docs.svg" width="156" height="156" alt="documentation"></a>
</p>

<p align="center"><a href="https://ko-fi.com/kenshi1299"><img src="docs/readme/en/kofi.svg" width="480" alt="a treat for Maty on ko-fi"></a></p>

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="24%" alt="Start screen with live tiles">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="24%" alt="Start screen, Modern Glass theme">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="24%" alt="Action Center with notifications">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="24%" alt="Metro lock screen">
</p>

<img src="docs/readme/en/h-important.svg" alt="important">

> [!CAUTION]
> **Important Installation Notice:**
> 
> In recent versions of Google Play Services / Google Play Store, Google has begun restricting sideloading for apps not distributed through its official store, flagging them as potentially harmful. I am actively working on resolving this issue, and updates will follow soon. If you wish to install the app and are blocked from doing so, you can temporarily disable Google Play Protect in the Google Play Store settings.

<h2 id="download"><img src="docs/readme/en/h-download.svg" alt="download"></h2>

<p align="center"><a href="https://github.com/developerkenshi-coder/MetroWinLauncher/releases/latest"><img src="docs/readme/en/download.svg" width="480" alt="download the latest release"></a></p>

`MetroWinLauncher-27.1S.apk`, for Android 8.0 (API 26) or newer.

1. Download the APK on your phone.
2. Open it. When Android asks, allow your browser or file manager to install unknown apps.
3. Press Home and choose **MetroWin Launcher** as the Home app. The first start shows a short tour, and every permission is optional.

<details>
<summary>Check the download</summary>

The APK is signed with this certificate (SHA-256):

```
B5:E0:52:EB:C5:48:EF:A1:C5:71:6B:85:E0:D2:0F:FC:BC:D3:0E:31:C6:76:1E:BC:C2:34:A9:DD:E7:DF:0C:61
```

Each release also has a `SHA256SUMS` file. To check both:

```sh
shasum -a 256 -c SHA256SUMS
apksigner verify --print-certs MetroWinLauncher-27.1S.apk
```

Android keeps the app updatable only with the same signing key, so install updates from this page. An F-Droid release is planned
for later; its APKs will be signed by F-Droid, so moving from one to the other will need an uninstall (back up from the launcher's settings first).
</details>

<h2 id="what-it-is"><img src="docs/readme/en/h-what-it-is.svg" alt="what it is"></h2>

MetroWin Launcher brings the Start screen of Windows Phone (Metro, 8 and 8.1) to Android: flat tiles that flip with live content,
an alphabetical app list, turnstile and tilt animations, and the system features a launcher can really offer. It has three looks
(*Classic*, *Modern Glass*, *Modern Droid*) with customizable colors, and while it is not on screen it only does what you started or turned on (music, alarms, downloads). It also brings its own apps (phone, people, messages, mail, calendar, photos, music, alarms, notes and more) in the same look, and an interface of its own for tablets.

<details>
<summary>More screenshots</summary>
<br>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="24%" alt="Photo hub, an album">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="24%" alt="Alphabetical app list with the Today card and search">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="24%" alt="Forecast page">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="24%" alt="Now Playing">
</p>
</details>

<h2 id="features"><img src="docs/readme/en/h-features.svg" alt="features"></h2>

<h3 id="start-screen"><img src="docs/readme/en/h-start-screen.svg" alt="start screen"></h3>

- **Tiles** in small, medium, wide and large sizes on a block grid, or any size you like by dragging the resize arrow; the number of columns follows the screen width, so tiles keep the same size in landscape and on tablets.
- **Up to three Start pages**, **folders** (drop a tile on another, multi-select, or "add to folder" from the app list), drag to reorder, **undo**, and **named layouts** (Home, Work, Travel) you can switch with one tap.
- **Tile styles**: standard flip, *Iconic* (big number and icon), *Cycle* and *collage* for photos; flip or slide transitions.
- **Add to Start**: contacts (with their photo), websites, Android widgets, Android settings, app shortcuts, quick-dial numbers, notes, lists, counters, countdowns, timers, a stopwatch, a wallet for loyalty cards, a To do list, a mail account.
- **Your photo behind Start** with parallax, zoom and framing, and the **accent color taken from the photo**; clock and date, a second time zone, titles for groups of tiles.
- **After the last tile** you choose the round arrow, three plain dots or nothing; **free mode** snaps big tiles to blocks and lets the others flow around the one you drop; the photo of Start stays still between two Starts; **landscape** has six columns on a phone on its side. In free mode a button closes the gaps.
- **Earlier Starts**: the last five copies of Start are kept by themselves (at most one every half hour), and a gesture can go through your saved layouts one by one.

<h3 id="live-tiles"><img src="docs/readme/en/h-live-tiles.svg" alt="live tiles"></h3>

Every one is optional and reads data only while it is pinned to Start.
- **Calendar**, **Photos** (and single albums), **People** (faces, birthdays, groups), **Phone** (missed calls).
- **Weather** with rain-soon, hour by hour, temperature chart, air quality and pollen (Open-Meteo), plus **Battery**, **Flashlight**, **Steps**, **Moon phase**, **World clock**, **Storage** and **Alarms**.
- **News and Finance** (off until you add them): news from Google News or any RSS feed you choose, exchange rates and a few cryptocurrencies.
- **Call history**: missed calls, the last calls with the contact's picture, today's talk time and who you call most.
- **Music** with cover and controls, and the **live tiles of other apps** (WhatsApp, Telegram, Instagram, Reddit, any app): the tile flips to show the conversation, the picture, the download progress or the song, by reading that app's notifications. Off until you turn it on, with a switch for each app.

<h3 id="app-list-and-search"><img src="docs/readme/en/h-app-list-and-search.svg" alt="app list and search"></h3>

- All the apps of every profile in alphabetical order, with a jump list, recent apps (★), most used, new apps, **categories**, app shortcuts, rename, hide and **lock an app** behind your screen lock.
- **Indexed search** that finds apps by name, initials (`gm` for Google Maps), several words in any order, what an app is for, and even typos; it also searches the launcher's settings, what is on Start, contacts, Android settings, calendar events and the web (DuckDuckGo, Google, Bing, Brave, Startpage, Ecosia or Qwant).
- **Quick answers** while you type: calculator, unit conversions, currencies, dates, time in other cities, timers and alarms, reminders, dice. A T9 dial finds contacts from digits.
- A **Today** card with the date, weather, next event and reminders.

<h3 id="action-center-and-notifications"><img src="docs/readme/en/h-action-center-and-notifications.svg" alt="action center and notifications"></h3>

- Four quick buttons you choose (eight more behind them): the **Wi-Fi** and **Bluetooth** buttons name the network and the device you are connected to, and a long press lists the networks around you or the paired devices. With Shizuku, the hotspot switches on the spot.
- **Volume, ringer, brightness**, flashlight strength, a timed silent mode and quiet hours.
- **Notifications** you swipe away, **reply to** from the panel, **group by app**, snooze, silence per app or by keyword, with a short history. Opening an app clears its notifications and the number on its tile. Buttons copy a code, open a link or call a number found in the text, and you choose whether notifications reach a **smartwatch**.
- An optional **Metro banner** and an optional **Action Center over other apps** (they use an accessibility service that reads nothing from the screen). The navigation bar can have an **Action Center** button (or a triple press on its logo), and, on phones whose fingerprint sensor reads swipes, a swipe down on the sensor opens it too (the service then asks Android for the swipes of the sensor, never for a fingerprint). With Shizuku, a swipe down on the bar can put it away together with Android's own bar (the phone is switched to the gestures until you bring it back; an app cannot do that by itself, it is a system setting). The bar can also be dark from sunset to sunrise: this asks once for the approximate location (off by default); the place, rounded to about ten kilometres, stays in the app on the phone, is sent nowhere and is not in the backup.
- **Recent apps** as cards of the launcher: the open mini apps (Notes, Maps, Files and the others) are cards like any app, to open again or to close with the cross; the other apps come from the usage access, and Shizuku (optional) adds real previews and a real stop. An optional switch opens them in place of Android's own (accessibility service, off by default).

<h3 id="lock-screen-voice-and-gestures"><img src="docs/readme/en/h-lock-screen-voice-and-gestures.svg" alt="lock screen, voice and gestures"></h3>

- A **Metro lock screen** with photo, big clock, next alarm, notification counts per app, weather and music. Android does not let a launcher replace its lock screen, so it works as the screensaver and has a preview in the launcher.
- **Voice commands** in English and Italian, recognized on the phone when your language is available: open an app, call someone, set a timer or alarm, flashlight, search, weather, and more.
- **Gestures** you configure: double tap, two-finger swipes, home pressed twice; predictive back; open-app animations (turnstile or expand).
- A **Glance screen** as a screensaver (the time and the icons on black, moving every minute) and **charging animations**: a banner when you plug the cable in, inside the launcher and over other apps, and a battery that fills in the status bar and on the lock screen (one switch turns it off).

<h3 id="looks-and-colors"><img src="docs/readme/en/h-looks-and-colors.svg" alt="looks and colors"></h3>

- **Classic** (flat Windows Phone), **Modern Glass** (frosted, rounded glass over a glowing backdrop) and **Modern Droid** (Material You), each in dark, light, by-the-hour or sunset-to-sunrise.
- The **20 Windows Phone colors** or a color of your own, a different accent at night, **OLED black**, text size and weight, icon shape, **icon packs** from the Play Store (ADW, Nova, Apex, Smart, Go) and **theme files** you can share.

<h3 id="backup-profiles-and-accessibility"><img src="docs/readme/en/h-backup-profiles-and-accessibility.svg" alt="backup, profiles and accessibility"></h3>

- **Backup** of the layout to a file or a folder (any folder Android can open), by hand or every 1, 7 or 30 days, and **encrypted sync between phones** through that folder (AES-256-GCM, key from your passphrase with PBKDF2-SHA256).
- **Work profile** and **private space** (Android 15), **Kids Corner**, and accessibility: TalkBack for every tile and row, text size, reduced motion, stronger contrast.

<h3 id="apps-built-in"><img src="docs/readme/en/h-apps-built-in.svg" alt="apps built in"></h3>

The launcher brings its own apps, in the same look and with the same theme, opening with the turnstile. They need no account of their own.
- **Phone** (keypad, recent calls, favorites, call filters, the photo of the contact on the whole screen during a call), a **People hub** (recent, all, what's new, favorites, a jump list and a card with the history of calls and messages), **Messages** (search, pin, archive, scheduled messages, a page for codes, backup to a file) and **Mail** (rules, send later, undo send, unsubscribe, offline reading, several messages at once).
- **Photo hub**: albums of your own and smart albums, a private vault, a trash kept for 30 days, scan to PDF, collage, GIFs, cleanup and similar pictures. A **photo studio** edits in steps you can change later and never touches the original, and a **video editor** cuts, adds texts and sounds, and separates the voice from the background noise. Everything is worked out on the phone.
- **Player** for video and music (subtitles, chapters, bookmarks, speed, small window), a **Music hub** (history, collection, playlists, audiobooks) and **Now Playing** (queue, lyrics, history, car mode). You can keep your own music app instead.
- **Alarms** (alarms, several timers, stopwatch, world clock) and **Call history** (recent and missed calls as tiles grouped by day, with search and statistics).
- **Maps** (OpenStreetMap: search, routes with turn-by-turn guidance, saved places, public transport) and **F-Droid** (browse, install and update apps). What each one sends is under [privacy and permissions](#privacy-and-permissions).
- **Files** (two panels, archives, search you can save, text editor, a protected folder, drives and cards) and **Storage Sense** (what fills the memory, and a step-by-step cleanup that uses the trash), **Data Sense** (data by day, hour and app with a monthly limit), **Battery**, and, with Shizuku, a **power** page that switches the phone off with a swipe.
- **Calendar** (months as pages you swipe, a day view with the hours and the line of "now", public holidays, calendars by web address) and **Weather** with local alerts and a rain radar.
- **Notes** (as tiles with color and date, reminders, dictation, and sketches with pen, highlighter and eraser), **To do** (drag to reorder, files and photos on a task), the **Recorder** (the live wave while it records), the **Calculator**, **Wallet** (stacked cards, and scanning a code with the camera: a camera permission, used only there) and **News** (offline reading, hidden words, read aloud).
- **Shizuku Terminal**, for people who run Shizuku: direct buttons you choose one by one, a battery doctor, sensors and monitor, more information about the phone, a terminal, apps and system pages, and **Metro settings** for Wi-Fi, mobile network, Bluetooth, date and time and sounds.
- **[MetroGram](https://github.com/developerkenshi-coder/MetroGram-Project/releases/latest)** is a Telegram client in the same style and an app of its own: its tile downloads it from GitHub when you ask, then shows its unread chats.

<h3 id="tablets"><img src="docs/readme/en/h-tablets.svg" alt="tablets"></h3>

<p align="center"><img src="fastlane/metadata/android/en-US/images/tenInchScreenshots/1.png" width="80%" alt="Start on a tablet, with the side panel"></p>

On a wide screen the launcher changes by itself (Settings, screen, tablet mode); phones keep their own layout.
- **Start** with groups of tiles side by side, very large tiles, folders that open in a panel and a layout of its own for landscape; apps, today or notifications in a **side panel**, and a **dock** with apps, pairs and folders.
- **Windows**: two apps side by side, free windows (Shizuku or desktop mode), a small calculator and a quick note over other apps.
- **Keyboard, mouse and pen**: shortcuts, type to search, right click, selection with Ctrl and Shift, pressure, lasso, palm rejection, drag and drop between apps.
- **Standby**: a wall panel, a night clock and a photo frame.

<h3 id="for-app-developers-your-own-tile-on-start"><img src="docs/readme/en/h-for-app-developers-your-own-tile-on-start.svg" alt="for app developers: your own tile on start"></h3>

If you develop an app, it can show a title, a short text and a counter on its own Start tile, like the live tiles of
Windows Phone. The tile flips to show the text, and the counter appears as a number. An app can only write to **its own**
tile, never to another app's: the launcher checks which app is actually calling, whatever the call claims.

<h2 id="privacy-and-permissions"><img src="docs/readme/en/h-privacy-and-permissions.svg" alt="privacy and permissions"></h2>

- **Every permission is optional** and powers one tile or one feature; the tour asks for each one only when you reach that feature.
- **Network** is used for the weather (Open-Meteo; only the city is sent, over https), and for the rest only by the features you use: news and finance, mail, maps, F-Droid, subscribed calendars and the ones below. There are no analytics, no ads and no trackers.
- **Rain radar** (weather page): nothing is loaded until you touch "show the radar". Then the map around your city comes from OpenStreetMap and the rain from RainViewer, which see only the wide area (a square of hundreds of kilometers) and your network address.
- **Lyrics** come from the song file or a `.lrc` file on the phone. Looking for them on LRCLIB is off by default; when on, it sends the title and the artist of the song.
- **ListenBrainz** (the songs you hear, on your own account) is off by default and needs your token, kept encrypted on the phone; when on, it sends artist, title, album and time.
- **MetroGram**: its page asks GitHub for the latest release when you open it, and downloads the file only when you press Download. The checksum, the package, the signing key and the version are checked, then Android asks you to confirm. The names and previews of chats on the tile are accepted only from the real MetroGram, and stay in memory.
- **Pictures, videos and voice** are worked on by the phone itself: the photo studio, the video editor, the search by color and the similar pictures send nothing.
- **Maps** (the mini app) talks to OpenStreetMap servers only while you use it: tiles, search (at most once a second), routes (one request for each route; the time next to each way of travelling, off by default, asks for three) and, only when you touch them, the name and hours of a place you tap (zoomed in), places near you or around a place, and "Search this area" (the part of the map in view); car parks, stations and stops near the route are off by default (the end or up to five points of the route go to Nominatim only when you touch the button); the elevation profile (Open-Meteo) is off by default. Public transport (buses, trains, metro, trams) is off by default: when you turn it on and search, the start and the end of the trip, the time and the filters go to api.transitous.org (a public service of the community, with the name and version of the launcher; the results are kept five minutes, nothing is asked in the background, except the next page of trips, asked once in advance when you look at the last trip of the list; you can write a server of your own), and the data come from the companies listed at transitous.org/sources. Behind the same switch, the stop near you, favorite stops, runs gone and the last vehicle ask the same service only when you touch their button, and the moving vehicles layer (its own switch, off by default) sends the area in view once a minute from zoom 14, while it is on and the map is in front, at most 240 times a day. The news of your city (page News, in the menu More; the city is searched on Nominatim when you touch Search and kept on the phone) send the middle of the city to the same service when you open the page or pull it down, one to three requests, at most 60 a day; their own switch, Alerts of my city (off by default), also asks once when the map opens, at most every six hours, with one notification a day and only if notifications are already allowed. The search of Start can offer a row that opens Maps for an address, coordinates or a map link (a switch in the options of Maps, on): nothing is sent from Start. Dictation in the search is off by default and uses the voice service of the phone, which may send the sound to its maker; the voice note on a saved place (off by default) records with the microphone of the phone only while you record, and stays on the phone with the photo you may add. All the network of Maps passes one gate: a failed request is tried again at most three times with a growing wait that respects Retry-After, identical requests are one, a new search calls off the one on its way, a counter on the phone counts the requests for each service (numbers only, no coordinates), and a switch (off by default) stops every request on a metered network. Answers of search, routes and nearby places are kept on the disk in the cache folder (at most 6 MB, only with the history on), and the saved places, lists and searches are kept in a SQLite file of the app, left out of every system backup; Home and Work can be sealed with a key of the Keystore (off by default). A server of your own is https, or plain http only on localhost (a server on the phone itself). Your position is never sent by itself, and a track is recorded only when you start it. A real drive keeps a foreground service with a one-line notification ("Guidance is on") and a button to end it, so the position and the voice go on with the screen off; the position is asked only while you use the app (no background location permission) and the signal state of the satellites is read only to say "GPS signal weak". A new route after leaving the road also sends the direction you go (a bearing) to the routing server; a road you mark closed stays on the phone for 12 hours. The next turn in a notification, the navigation over the lock screen and the saved routes in the backup are off by default: they show or keep where you go and send nothing over the network. Three more switches in the options of Maps, all off by default: the log of requests on the phone (service, page without its address, code and time, never a place; without it the log lasts until the map closes; you see it and clear it in Health of Maps, and the report you may share from there has no place in it), the position rounded to 3 decimals (about 100 m) in shared links and in the search of places near you, and the window hidden from screenshots and the list of recent apps during a drive and on Saved, Home and Work. The reminders of a trip are written in a file of the app and set again after a reboot; links that come in are read only if they are geo: or a link of a map site, and names that come in from a file are cleaned. The list of what is sent and to whom is inside the app.
- **F-Droid** (the mini app) talks to `f-droid.org` only while you use it (or once a day on Wi-Fi while charging, if you turn that on): a small signed file first, the catalog (about 74 MB) only if it changed, icons, and the apps you install, whose hash, package name, version and signature are checked before anything is installed. Screenshots and the cover picture are fetched only if you turn that on and touch "Show screenshots"; a button that hands the description to a translator app (off by default) sends the text only when you touch it. The signature and the key of every catalog are checked. Other repositories (IzzyOnDroid, F-Droid Archive, your own) and a proxy are off until you turn them on; the catalog is kept on the phone, out of any backup, and what you search never leaves it. The look for updates in the background (off by default, one notification a day, nothing installed by itself unless you also turn on Shizuku and the night window) uses the same small signed file; installing without Android's question needs Shizuku, which you start yourself, and works only when you turn it on. The page "What this app sends" lists every address it contacted and when; "About and diagnostics" keeps, on the phone only, the last request (host, HTTP code, time, size) and a button that copies a report with no app name and no search in it; the index comes gzip-packed (about a third of the bytes); the blog of F-Droid is added to News only when you ask for it; there is no identifier, no analytics, no cookie, and every request carries the same plain name. Nothing is fetched before you ask for the first catalog; private mode keeps searches, favorites and lists in memory only, and one button erases everything the app keeps. The lists you make (and your notes) never leave the phone except in a file you save yourself; the search of the launcher looks in the catalog on the phone only if you turn that on, and asks the network for nothing. The app uses `REQUEST_INSTALL_PACKAGES` (to hand a checked file to Android) and `QUERY_ALL_PACKAGES` (to know which apps are installed and which have an update); neither is sent anywhere.
- **Banking apps** are protected by default: with one in front, the launcher draws nothing over it (no banner, no bar). The switch is in *Privacy and security*.
- **No Google service is required**: the news tile reads Google News by default or any RSS feed you choose, web search uses the engine you pick, and links to maps, notes or calendar open whatever app you have for them.
- Calendar, contacts, photos and call log are read **only for the tiles you pin**; counters, searches and history stay on the phone and are not part of backups.

The full table of permissions, with what each one is for, is in the [documentation](docs/DOCUMENTAZIONE.md#permessi).

<h2 id="build-from-source"><img src="docs/readme/en/h-build-from-source.svg" alt="build from source"></h2>

You need JDK 17 or newer and the Android SDK (platform 36).

```sh
git clone https://github.com/developerkenshi-coder/MetroWinLauncher.git
cd MetroWinLauncher
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleOptimized      # the release build signed with the debug key: lighter on battery, installs over the debug build
./gradlew testDebugUnitTest      # unit and UI tests on the JVM
```

`assembleRelease` signs with the key described in `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), which is never
committed; without that file the release APK is left unsigned, which is what F-Droid needs.

<h2 id="documentation"><img src="docs/readme/en/h-documentation.svg" alt="documentation"></h2>

The complete documentation, in Italian, covers every feature, every setting, the permissions, the architecture and the limits of what a launcher can do on Android:
**[docs/DOCUMENTAZIONE.md](docs/DOCUMENTAZIONE.md)**. The release history is in [CHANGELOG.md](CHANGELOG.md).

<h2 id="contributing"><img src="docs/readme/en/h-contributing.svg" alt="contributing"></h2>

Bug reports and ideas are welcome in the [issue tracker](https://github.com/developerkenshi-coder/MetroWinLauncher/issues), in English or Italian.
For a bug, tell us the phone, the Android version and the launcher version (*settings → tools → about*). Pull requests are welcome; please open an issue first for anything big.

<h2 id="license-and-credits"><img src="docs/readme/en/h-license-and-credits.svg" alt="license and credits"></h2>

Released under the **GNU General Public License v3.0 or later** ([LICENSE](LICENSE)).
Weather data by [Open-Meteo.com](https://open-meteo.com/), licensed CC BY 4.0. Fonts are Selawik (Microsoft, SIL Open Font License 1.1). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

MetroWin Launcher is an independent project. It is not affiliated with or endorsed by Microsoft; Windows Phone is a trademark of Microsoft Corporation.
