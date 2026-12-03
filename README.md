# Uno Launcher

A private, iOS-inspired Android launcher for Google Pixel phones running [GrapheneOS](https://grapheneos.org): a glass home screen with a right-side dock, a dynamic island at the camera, a local keyboard, a library of built-in widgets, and no accounts, servers or tracking of its own.

Uno Launcher is a personal fork of [jakesgoodapps/DuoLauncher](https://github.com/jakesgoodapps/DuoLauncher) (MIT). It has grown a dynamic island, widgets, folders, a keyboard and a private news feed. The primary design target is the Pixel 10a; other Pixels use the same layout.

## Contents

- [Download and install](#download-and-install)
- [How to use it](#how-to-use-it)
- [Features](#features)
- [Privacy and permissions](#privacy-and-permissions)
- [Known limits](#known-limits)
- [Build](#build)
- [Documentation, feedback and licence](#documentation-feedback-and-licence)

<p>
  <img src="docs/images/duo-launcher-cover-home.png" width="240" alt="Uno Home on a phone-sized emulator, with its right-side dock">
</p>

<p align="center">
  <img src="docs/images/uno-molten-night.webp" width="190" alt="Home over the Molten metal wallpaper at night: ember contours bending into one another over black">
  <img src="docs/images/uno-molten-day.webp" width="190" alt="Home over the Molten metal wallpaper by day: ice-blue contours over black">
  <img src="docs/images/uno-wallpapers.webp" width="190" alt="The built-in wallpaper picker">
  <img src="docs/images/uno-edit-home.webp" width="190" alt="Edit Home: icons wiggle and free cells show">
  <img src="docs/images/uno-island-style.webp" width="190" alt="Island style: presets, shapes, motion and colours">
</p>

Screenshots show sample data on a phone-sized emulator, and some predate the newest features.

## Download and install

**[Download the latest APK](https://github.com/everettpenne/UnoLauncher/releases/latest)**: on the release page expand **Assets** and tap the `.apk`. Every release also carries `SHA256SUMS.txt` and its release notes. Browse [all releases](https://github.com/everettpenne/UnoLauncher/releases).

**Status: experimental, for Pixel phones on GrapheneOS.** It builds for Android 12 or later (minSdk 31, targetSdk 36), but only current GrapheneOS releases are the target. Development and testing use emulators (a 1080 × 2400 phone, close to the Pixel 10a, and a wide 2208 × 1840 window); **it has not been verified on a physical GrapheneOS device**, and emulator results do not establish compatibility with real hardware. Each release's notes list what was and was not tried.

1. Open the downloaded APK, allow installation from that source if Android asks, and open **Uno Launcher**.
2. Look around before choosing **Set as home app**; when ready, select Uno Launcher in Android's Home app settings. Installing it does not select it automatically.
3. To switch back: Android **Settings → Apps → Default apps → Home app**, then pick your previous launcher.

**Updating.** Releases are signed with one key, so a new release installs over the old one. Uno can check GitHub for you (**Launcher settings → Updates**) and hands the download to Android's installer, which always asks you to confirm. The updater only talks to GitHub, refuses a release without a published checksum, checks the checksum, and checks that the APK carries the same signing key as the app you already have. A differently signed developer or debug build cannot be updated by a public APK; see [release and update notes](docs/public-release.md). Uninstalling or clearing storage removes the saved layout and widget bindings, so make a backup first if you care.

## How to use it

### The basics

| To do this | Do this |
| --- | --- |
| Change Home pages | Swipe sideways across Home, the dock or the right rail (one page per swipe) |
| See all apps | Swipe past the last Home page, or tap the page control. Search is built in |
| Open launcher settings | **Swipe up anywhere on Home** (not from a scrolling widget), or long-press empty space and tap **Launcher settings** |
| Search everything | Pull down on Home away from the top edge, or tap the magnifier in the island's search field. The search panel grows out of the island. Apps, contacts, answers and feeds in one box; **Enter** opens the top app, or, with no app to open, runs a web search in your browser with your words already in it. With no match it also offers F-Droid, Aurora or a web search in the app you pick. With the separate Uno Lab app installed, an optional **Ask Qwen** row answers questions on the phone, using the phone facts the question needs (date, battery, alarm, calendar, messages and more, each switchable under Extras › Search › What Qwen Can See) |
| Search the web from the island | Open the island, type in its **Search the web** field and press Enter: your browser (Vanadium if installed) opens on the results page |
| See notifications | Pull down from the top-left of Home (needs the optional shade service, see below) |
| Open the control panel | Pull down from the top-right of Home: media, volume, brightness, ringer, flashlight, Focus, shortcuts and a hand-off to Android's Quick Settings |
| Rearrange Home | Hold an empty cell (or choose **Edit Home Screen** from an app's, widget's or folder's menu); moving anything on Home also leaves Home in it. Icons wiggle and show a **−** badge; drag any icon at once, with no long press, to any free cell (the icons make room and the cell under your finger is marked); drag the arc at a widget's or folder's corner to resize it; tap **−** to take an app off Home; **+** adds apps or a widget; **Done** or Back leaves. A drop that just misses a cell lands in the nearest one |
| Move an app or widget | Long-press, then drag. Hold at a screen edge to change or create a page |
| Make a folder | Drop an app onto the **middle** of another app. Drop nearer the edge to just move it there. Drop an app on a **large folder** to put it inside |
| Add to the dock | Drag an app into a free dock slot (move one out first if the dock is full) |
| Open My Feed | Swipe right from the first Home page, or tap the compass |
| Use split screen | Long-press an app, **Open in Split Screen**, then pick the second app |

The ring around the clock shows battery, the arcs inside it show Wi-Fi strength, and the dots show cellular strength.

### Set it up

Open **Launcher settings** (swipe up on Home). It is grouped like iOS Settings:

- **Look:** *Wallpaper & glass* (a private launcher photo, the Android wallpaper, liquid glass and its refraction, colour from your wallpaper, light, dark or sunrise-to-sunset) and *App icons* (original, themed in the launcher's colours, or tinted by your wallpaper).
- **Home:** *Home layout* (icon size, row spacing, dock position, which apps sit on Home, widgets per page, separate layouts for a single page and for a wide window), *Gestures & feel* (app names, the status display, what the pull-downs do, haptics and sounds), *Search*, and *Control panel & Focus* (tile order, panel shortcuts, apps Focus hides).
- **Island & keyboard:** *Dynamic island* and *Keyboard*.
- **Privacy:** *Notifications & privacy* (notification access, badges, and a ledger of every permission, what it is for and what it can see).
- **More:** *My Feed*, *Backup*, *Updates*, *Help & setup*.

### Widgets, large folders and the widget library

Long-press empty space, choose **Widgets**, and pick one.

- **Android widgets** from your installed apps: Android asks you to allow the binding, and the provider may have its own setup. Resize them from their options; scroll them by swiping inside; hold still to pick one up.
- **Widget stacks:** open a widget's options and choose **Stack another widget here**; use the dots down its right edge to flip between the stacked widgets.
- **Large folders** (2 × 2, wide 2 × 1 or tall 1 × 2): a folder that shows its apps on Home so each opens with one tap. Tap it, then **Choose folder apps** to pick up to 24 apps and name it. Resize it like any widget.
- **Widget families and personal widgets**: widgets that are alternates are one widget with a **Face** (Clock, Calendar, Battery, Notes, Tracker, Sky, Timer), and each of Uno's widgets takes its own typeface (seven bundled open-licensed variable fonts with sliders), colour, title and reacting figures in Customize.
- **Uno widgets**, drawn by the launcher itself with no permissions: **Battery** (ring, time to full), **Month** (calendar with today marked), **Day, month and year** (progress and days left), **Moon phase** (and when the next full or new moon is), **Countdown** (tap to set a name and date, optionally repeating every year for a birthday), **Note** (tap to write), **Counter** (tap to add, small button to subtract, tap the name to rename or reset), **Timers** (5, 10, 25 and 45 minutes, running in the island) **Analog clock** (hour and minute hands and the date), **Next alarm** (the time of your next clock-app alarm and how long until it; tap to open the clock app; it asks Android for that one answer, which needs no permission) and **Sunrise and sunset** (needs a place set under Wallpaper & glass, Appearance). Countdowns, notes and counters are stored in the app's private storage and are part of layout backups.

### The dynamic island

The pill around your camera shows what is happening, and opens into a small panel.

- **Tap** it to open the panel (time, time-to-full while charging, music, a call, a Live Update, your widget, a web-search field, and shortcuts to the feed and settings). **Swipe up** or tap outside to close it. **Long-press** it for tools: a flashlight, a timer and a stopwatch, plus Android's own **Internet** and **Volume** panels.
- **Several things at once:** the pill carries two; a third and fourth pop out as round **bubbles** beside it. Tap a bubble to bring it to the front, or flick across the pill to turn the order.
- **Music and privacy marks:** while music plays its colour fades across the island, and the pill is wide only while sound is playing. Paused music worth returning to (a title, part-way through, longer than 30 seconds) leaves the pill and waits on the open island for two minutes (a setting); finished videos and short clips just fade out. Camera, microphone and screen-recording use show as small green, orange and red dots beside the pill, so they sit alongside a call or music instead of replacing them.
- **Notification cards:** with notification access on and "Show new notifications in the island", the island drops down a card for each new notification and tucks away after a few seconds (set per app). You choose how much it shows: the app's name only (the default), plus the title, or plus the text; words you list keep a notification's text off the island. Tap the card to open the notification.
- **What it shows:** downloads and uploads (a progress ring round the app's icon), turn-by-turn navigation, music (title, artwork, controls and a seek bar you can tap or drag), calls (caller and time), timers and the stopwatch, **Android 16 Live Updates** (a ride, a delivery, a timer), camera and microphone marks, a red mark while the screen is recorded, VPN and USB-data alerts, headphone and Bluetooth audio connecting, ringer, airplane and Do Not Disturb changes, charging, and optionally a peek when a notification arrives.
- **Over other apps:** turn on **Island everywhere** and grant "Display over other apps". If you also enable the optional shade service, the island is drawn above the status bar so it can be tapped. It steps aside in landscape (video and games).
- **Shortcuts and buttons:** the open island carries the apps you picked under *Control panel & Focus → Shortcuts in the panel* (up to five, one tap each), and Search, Feed and Settings buttons. Over other apps those buttons open Uno on that screen, because an overlay cannot take typing. During a call the card has an **End** button.
- **A widget in the island:** choose one Android widget in *Dynamic island* settings for the open panel to show.
- **Control:** every switch is in *Dynamic island* settings, including **Apps that can use the island** (switch off any app's Live Updates and peeks).

### Uno Keyboard (optional)

In *Keyboard* settings, enable it in Android's keyboard settings and select it when typing. It is flat and iOS-like, with key previews, long-press accents and symbol variants, suggestions and autocorrect from a bundled word list (English; they never learn from what you type and switch off in password fields), an emoji panel, a Paste button (the clipboard is read only when you tap it), space-bar cursor sliding, one-handed mode and a number row.

### Backup and Focus

- **Backup** (*Launcher settings → Backup*): **Save** writes a JSON file to a place you choose; **Restore** shows a review before changing anything. It carries your Home layout, folders, widget placements, large folders and widget notes, and your Uno settings (not your location, browser choice, photo background, or widget stacks).
- **Focus** hides the apps you pick from Home and All apps until it is turned off (from the control panel); nothing is uninstalled.

### Shade gestures (optional)

Pulling down for Android's own notification and Quick Settings panels needs an accessibility service. It is off until you turn it on, **cannot read the screen or tap or type for you**, and is only used to open those two panels and to draw the island above the status bar. **No thanks** (or dismissing the prompt) stops the question for good, and Uno works the same without it.

## Features

- A persistent right-side dock, vertical status indicators, and, on a wide window, two pages side by side.
- Android widgets with visual picking, resizing and native scrolling; widget stacks; large folders; and a library of nine built-in widgets.
- App dragging, drop-to-make-folder, edge-drag page creation, Home folders, and separate personal and work catalogs where device policy permits.
- A dynamic island with Live Updates, music, calls, timers, privacy marks, system alerts, bubbles, a hosted widget and per-app control.
- A control panel, Focus, Spotlight-style search with app hand-off, badges, and contact search (all optional).
- An iOS-inspired look in the Inter typeface: liquid-glass dock, widgets, sheets and controls that blur and refract what is behind them (adjustable, with an off switch), continuous corners on icons, panels, sheets and widgets, a spring-scale press with no ripple.
- My Feed: a private RSS/Atom news feed, the page before the first Home page, with no Google account or app. It starts empty and contacts nothing until you add a feed.
- Uno Keyboard, a local on-screen keyboard.
- Photo wallpapers, light, dark and sunrise-to-sunset appearance, layout and settings backup, and a self-updater.

Android still controls the lock screen, recents and system app transitions.

## Privacy and permissions

No launcher account, server, advertising, analytics or automatic crash upload is used. Layouts, notes and backgrounds stay on the device unless you export or share them. Read [PRIVACY.md](PRIVACY.md) for the full list.

- **Network:** the launcher contacts only the https feed addresses you choose (redirects never leave that host) and GitHub for updates and the release page. Revoking GrapheneOS's Network permission leaves everything except those two working.
- **Everything optional is off until you use it,** and declining any one only turns off that feature: notification access (badges, track titles, Live Updates, island peek; chat and message text is never read: the only text taken is a promoted Live Update's title, body and status, a navigation instruction, and, if you turn it on, the title or text on the island's notification card), contacts (search), "Modify system settings" (the brightness slider), Do Not Disturb access (Silent), exact alarms (to-the-second timers), location once (sunrise, sunset; approximate or precise, kept rounded to about 11 km), "Display over other apps" (the island above other apps) and the accessibility service above.
- **The island is drawn over banking and password apps** when Island everywhere is on, because Android gives a launcher no way to tell which apps are secure. It cannot be tapped through; turn Island everywhere off if you do not want it there.
- **Photos:** the system picker grants access to chosen images only. **Google features:** the installed Google app's own settings apply.

## Known limits

- My Feed works without the Google app, reads RSS 2.0 and Atom with plain summaries, and needs a browser to open stories.
- Work apps and widgets remain subject to administrator policy. Private Space is not supported yet, folders do not nest (as on iOS) and are not in the dock yet; the reasons are in [Non-goals](docs/design.md#non-goals-for-now).
- Imported Android widgets must be bound again; backups exclude widget stacks, photo backgrounds and system widget capabilities. A large folder or widget restored on another phone keeps its apps only where the same apps exist. Known problems and unverified features are listed in [future fixes needed](docs/future-fixes.md).
- The full-screen rule is landscape only (portrait full-screen apps cannot be detected without reading other apps' windows, which Uno will not do). Moon phase is the mean cycle and can be hours off.
- Secure lock-screen replacement and hinge-driven cross-display animation are outside scope.

## Build

Use JDK 17 or Android Studio's bundled JDK, Android SDK 36 and the included Gradle wrapper. Set `ANDROID_HOME` or a local `sdk.dir` in `local.properties`.

```sh
./scripts/gradle.sh :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The debug APK is at `app/build/outputs/apk/debug/app-debug.apk`. Release builds use R8 and resource shrinking; private signing material stays outside the repository, and a tag starting with `v` builds and publishes a release through GitHub Actions. Follow the [release instructions](docs/public-release.md).

The project is Kotlin and Jetpack Compose with native widget hosting. Unit tests cover the pure rules; instrumented tests run on disposable emulators (some fixtures need Google, Clock and Chrome and are not for your everyday phone). The [code map](docs/architecture.md) explains the main components and the gesture and widget constraints; [design notes](docs/design.md) cover the details.

## Documentation, feedback and licence

[User guide](docs/user-guide.md) · [Troubleshooting](docs/troubleshooting.md) · [Island roadmap](docs/island-roadmap.md) · [Future fixes needed](docs/future-fixes.md) · [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md) · [Data and permissions](PRIVACY.md)

Use the issue templates with version, phone model, Android version and reproduction steps, and review screenshots and logs for personal and work information first.

Source is under the [MIT licence](LICENSE); dependency notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). This independent project is unaffiliated with Apple, Google, Samsung or GrapheneOS. The default wallpaper is drawn locally and app icons come from installed apps. Apple research media and Google application code are excluded from the public source and APK.
