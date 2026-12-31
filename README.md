# Bluetooth+

A modern Bluetooth app for Topway (Allwinner T3L) Android car head units, with early, untested support for NWD units: music, phones, calls,
contacts, songs from a USB stick with their covers, a driving screen, a home screen widget, and the
unit's Bluetooth name and PIN. In English, or in Arabic if chosen in Setup.

![Home page](screenshots/home.png)
![Driving screen](screenshots/drive.png)

**Status: 0.52, early.** Bluetooth music, calls and contacts work on a real unit (Android 8.1, TW2-X).
Everything newer than 0.5 has only been tested on a simulated unit so far.

## Install

1. Copy [bluetooth-plus-0.52.apk](releases/bluetooth-plus-0.52.apk) to a FAT32 USB stick.
2. Install it on the unit. Keep the original Bluetooth app.
3. On a phone or simulator, use **Start demo**: real Bluetooth needs a Topway or NWD unit.
   On another unit, **Setup > Bluetooth > Unit report** copies its Bluetooth apps and a list of its parts to a USB stick.
   After a folder is picked on the Songs page, the demo plays the songs in it.

## Covers

The unit's Bluetooth sends no pictures. **Songs > Choose a folder** picks a folder of music files,
and covers come from inside those files or from a `cover.jpg` or `folder.jpg` beside them. A song
that plays over Bluetooth gets the cover of the file with the same title and artist.

**Setup > Music > Online covers** is off at first. When it is on and the files have no cover, song and
artist names go to Apple's music search.

The names and covers of songs are saved the first time, on the drive that holds the songs (`Android/data/app.btplus.car/files/saved`), so a start doesn't open every song again. A song that changed is read again by itself. Deleting that folder is safe.

## Songs and covers from an iPhone

The Grim app can send songs, and the cover and lyrics of the song it plays, over the iPhone's hotspot or a shared Wi-Fi network. The sound stays on Bluetooth.

1. Turn on **Setup > Phone link** and connect the unit to the hotspot.
2. Open **Car** in Grim's menu and enter the code from Setup.

With Grim open or playing, **Songs > iPhone** lists its songs and plays them there, the top bar shows the iPhone's battery, and Grim can send videos for the idle screen or open a web page here. Its song can also be moved on the timeline here, which Bluetooth alone has no known command for. **Setup > Bluetooth > Move Bluetooth songs** (experimental) tries the unit's unused media keys while a song plays, and keeps the ones that wind it forward or back.

**Songs > Videos** lists every video on the USB stick (MP4 and others that the unit can play). Tap one to watch it once, with sound. Grim shows the same list, can send a video from the iPhone and play it here. The picture is hidden while the car drives, if the unit knows its speed.

**Setup > Phone link > Keep the link alive** is experimental. It lets the link go on behind other apps, keeps the unit's Wi-Fi awake, and looks for the phone's hotspot again when it starts late or is gone for a while.

Grim's **USB Files** page opens the folders on the stick, sends and copies files, makes folders, renames and deletes. Android asks once for each stick before Bluetooth+ may change files outside its own folder. The question comes with the first change, or from **Setup > Phone link > Files on the USB stick**.

It is off by default, and only phones that entered the code can send anything. Received songs are in the app's own folder, on the USB stick if there is one, so Android deletes them when the app is uninstalled.

## Bluetooth+ Remote for Android phones

[bluetooth-plus-remote-0.3.apk](releases/bluetooth-plus-remote-0.3.apk) (Android 6 or newer) does from an Android phone what Grim does from an iPhone, as far as the music goes: it shows what plays in the car with its cover, plays, skips and moves it, searches the songs and playlists on the USB stick, and sends places, links, text, songs and MP4 videos. Places can come straight from Google Maps with **Share > Bluetooth+ Remote**.

1. Turn on the phone's hotspot and connect the unit to it.
2. Turn on **Setup > Phone link** in the newest Bluetooth+ in the car.
3. Type its code in the Remote.

It is built with `remote/build.sh` and tested against the car app with `remote/test/test.sh`.

## Grim-Store

**Setup > Look > Grim-Store** shows looks, clocks, wallpapers, icon packs, idle videos, start sounds and apps from one list in this repository, with pictures. Nothing is downloaded or changed before a yes on the unit. [presets/README.md](presets/README.md) explains how to add an item.

## Guest mode

A guest can choose a video for the car from their own phone, with no app and without joining the hotspot.

1. Open **Setup > Phone link > Guest mode**, or the button on **Songs > Videos**, and start it. It can also be a shortcut on Home.
2. The guest scans the code on the screen. A page opens in their browser, over their own mobile data.
3. They search for a video or paste a YouTube link. It shows up on the car's screen, and plays only after a tap on **Play** there. It opens in a YouTube app on the unit, such as SmartTube.

The code is new each time and stops working when guest mode ends, by hand or after 30 minutes without use. The link travels through two public message brokers at once, [EMQX](https://www.emqx.com/en/mqtt/public-mqtt5-broker) and [HiveMQ](https://www.hivemq.com/mqtt/public-mqtt-broker/), locked with a key that is only in the code, so they can't read it. These brokers are meant for trying things out and promise nothing, so guest mode is experimental. A guest can only name a YouTube video. They can't see or change anything in the car.

**Play all** puts the videos in SmartTube's own queue, in the order they came, and **Add to playlist** does it with one. The first starts at once and the others follow about 15 seconds later, when its player is open. Opening Bluetooth+ before that leaves the rest for later. This needs a SmartTube that can be told to add to its queue, such as 33.05.

**Where videos open** is up to you: **Setup > Phone link > Play videos in**, or the button on the guest mode page. The Bluetooth+ player is `docs/w/index.html` with YouTube's own embedded player, in Android's web view, so it needs no account. It plays playlists, shows search results and stops while the car drives. SmartTube, NewPipe and other apps that open YouTube links are offered when they are installed; playlists also work in SmartTube. `test/video-page.js` tests the page.

**Favorites** are kept twice: up to 50 on the unit, which also go into the backup, and a guest's own on their phone.

**Search** has two ways. **Search in the car** sends the words, and SmartTube opens with the results after a tap on the unit. With a key for the YouTube Data API in `docs/g/search.json`, the results also show on the page itself, up to 100 searches a day; after that the page switches to the car. The guest's phone keeps results for a week. The key is public there, so limit it to the website `https://alsh3la.github.io/*` and to that one API.

**Place** sends a destination: the guest types a name and picks it from a list, or pastes a Google Maps link or an address. It can also send where the guest is. Names are looked up in OpenStreetMap through [Photon](https://photon.komoot.io), or [Nominatim](https://nominatim.org) when that is down; both are free for occasional searches. The way opens in the unit's map app after a tap there. The place travels locked like the links and never goes into the log.

The page is `docs/g/index.html`. It needs GitHub Pages: **Settings > Pages > Deploy from a branch > main, /docs**. `test/guest-page.js` runs the page against the app.

## Updates, What's New and the log

**Setup > App** checks for updates. **What's New** there lists every version. The list is [res/raw/whatsnew.json](res/raw/whatsnew.json): a copy comes with the app, and new entries on GitHub are added to the file on the unit, so it also opens without internet. The buttons "Works" and "Doesn't work" only write to the log.

**Version before** goes back one version and keeps the settings. Android refuses an older version number, so `make-back.sh` builds the older version again with a higher number, listed in `releases/back.txt`. The unit keeps that file, with a copy in the folder `go-back` on the USB stick. If the app closes by itself three times soon after a start, a separate page offers the same.

A phone that entered the code can get the log: **Car > Send the Car's Log** in Grim, or **Menu > Send the car's log** in the Remote. It holds the unit's model and version, a list of the apps that came with the unit, the answers and the log, but no names, phone numbers or songs.

## Trips and the A/C test

The welcome screen shows the distance, driving time, average and top speed of the last trip, and the driving screen those of the current one. They come from GPS. Only the sums are kept. **Setup > Help > A/C test** tells whether a Topway unit hears the car's air conditioning. It only listens.

## A stick that is ready to play

Open [pc/bluetooth-plus-stick.html](pc/bluetooth-plus-stick.html) in Edge or Chrome on a computer
and choose the USB stick. It makes this folder, which the app uses by itself:

```
Bluetooth+/
  Music/      songs, in folders if you like
  Playlists/  .m3u8 or .m3u files; one called Favorites gives its songs a star
  Themes/     .theme text files, with their background pictures
  Videos/     .mp4 files for the idle screen (Setup > Idle video, off at first)
```

A theme has a line for each part: `name`, `background`, `panel`, `raised`, `accent`, `text`, `soft`
(colors such as `#FF5A9A`), `corners` (0 to 2), `covercolors` (on or off) and `picture`. Themes stay
dark: colors that are too bright for a background are darkened.

## Home screen

The Home page has the time, the song, favorite contacts and up to five favorite apps or shortcuts.
**All apps** opens the launcher with favorites, recent apps, shortcuts and every app; hold one to
give it a star. **Setup > Home screen** makes the page the unit's home screen, and **Turn off** there
brings the old one back. That also happens by itself if the app fails twice within a minute.

## Navigation

The **Map** page starts directions in the unit's map app (Google Maps, Waze or any other): type a
place, or use Home, Work and the last places. Grim can send a place too.

Grim can also be the unit's GPS. In the unit's **Developer options > Select mock location app**, pick
Bluetooth+, then turn on **Be the car's GPS** in Grim's Car screen. Without news from the phone for
15 seconds, the unit's own GPS takes over again. Places and locations are never written to the log.

With Google Maps, the driving screen can show only the next turn, the street and the arrival time while Maps
guides in the background, so the unit doesn't have to draw the map. Allow it in Setup > Map. Bluetooth+ then
reads Google Maps' notification and no other app's.

With "Your iPhone" as the map app, Grim finds the way on the iPhone, and only the next turn shows here. Grim can also
play a playlist through Siri, exchange copied text, and send a photo as the wallpaper (**Setup > Look** removes it).
**Setup > Look > Home page panels** hides the background behind the icons, contacts or music player.
While Grim is connected, the unit tells it where the car is, so the iPhone knows where you parked. The unit doesn't store that place.

When the car starts, a **welcome screen** shows the time and the last music for a few seconds, and the weather and the next
appointment if Grim sent them. **Setup > Driving** has its switch, your name and a try-out. Appointments stay in the app's own storage until Grim
stops sharing them or the phone is forgotten.

**Setup > Start > Start sound** plays your own sound when the car starts, in place of the spoken welcome. It ends after 15 seconds with a soft fade.
Send one from Grim, or choose a song or a file from `Bluetooth+/Start sounds` on the stick. The app keeps its own copy, so it doesn't wait for the stick or the phone.

A Google Maps link sent from Grim is turned into its place first, so it also works in map apps such as Organic Maps. That needs internet.

## Driving

In **Setup > Driving**:

- **Open with the car** opens the app when the unit starts, and **Continue my music** plays what played last, from the phone or the stick. Both are off at first. The radio is never stopped for it.
- **Floating music controls** stay over a map that was opened from here, or over every app. Drag them where you like, or shrink them to the cover.
- **Speed** shows on the driving screen, from the iPhone's or this unit's GPS.

## Lyrics

They come from a `.lrc` file beside the song or from inside it (ID3 USLT and SYLT, FLAC, M4A). Lines
with times follow the song, also when the same song plays over Bluetooth.

## Updates

The app reads [releases/update.txt](releases/update.txt) when it starts: version code, version
name, APK address, notes. When that is newer, Setup offers to install it. To release a version,
raise both versions in `AndroidManifest.xml`, build, add the APK to `releases/` and edit that file.

## Log

With a USB stick plugged in, the app writes
`Android/data/app.btplus.car/files/bluetooth-plus-log.txt`. It holds commands, reply codes and
errors, but no names, phone numbers, songs or PIN.

## Turning the original app off

Bluetooth+ takes over the original app's background work, such as call pop-ups, when that app
(`com.tw.bt`) is off. **Setup > Turn original app off** does that, without Wi-Fi or a computer, if
the unit's debugging service listens on port 5555. The same button turns it back on. Restart the
unit after each change. This is untested on a real unit.

The button works only when Setup says "Safe to turn the original off: yes". On other units the sound
may run through the original app. From a computer, the same is
`adb shell pm disable-user --user 0 com.tw.bt`, and `adb shell pm enable com.tw.bt` to undo it.

## Build

Needs a JDK and the Ubuntu packages `aapt apksigner zipalign libandroid-23-java dalvik-exchange`.

    ./build.sh <keystore> <password-file>

The signing key is not in this repository. An APK signed with another key can't update an installed
copy: uninstall the old one first. `test/run.sh` explains how to run the tests.
