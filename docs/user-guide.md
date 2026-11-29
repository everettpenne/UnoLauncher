# Uno Launcher user guide

Uno Launcher is an experimental Android launcher designed around a phone, a four-column Home grid, and a four-position dock on the right. A phone shows one Home page at a time. On a wide window it adds an editable workspace on the left: the first view pairs that workspace with Home 1, followed by Home 1 + Home 2, Home 2 + Home 3, and so on.

## Start and switch launchers

On a fresh install, **Welcome to Uno Launcher** offers **Choose Home app**, **Add a widget**, **Explore Home**, and **Not now**. Choosing or skipping setup does not prevent later changes.

To make Uno Launcher the launcher, choose **Set as home app** in Launcher settings, or open **Backup & about → Help & setup** and choose **Set Uno Launcher as Home**. Android owns the final Home-app chooser. To switch away later, choose **Change home app**, or use Android **Settings → Apps → Default apps → Home app**. The exact Android path may vary by device.

## Move around Home

- Swipe horizontally across Home, the dock, or the right rail to move one page per gesture.
- Swipe right from Home 1 for **My feed**. On a fresh install the feed page is empty: it offers the GrapheneOS announcements and release feeds, and nothing is contacted until you tap one. Swipe left, press Back, or use its right-pointing arrow to return.
- Swipe past the last Home page for **All apps**. Its **Search apps** field always searches installed apps locally.
- The dock and its search control stay on the right. The page controls also open My feed or All apps.
- Pressing the system Home control from an app returns to the Home page or pair of pages you last had visible. From All apps, search, or My feed it returns to the last Home view.

## Customize Home

Swipe up anywhere on Home to open **Launcher settings** (not when the swipe starts on a widget that scrolls itself). You can also long press an empty Home cell to open **Add to Home**, then choose **Widgets**, **Wallpaper**, or **Launcher settings**. If every cell is occupied, long press the slim wallpaper margin at the left edge of the grid. The settings are grouped like iOS Settings:

- **Appearance:** **wallpaper & glass** (launcher photos, Android wallpaper, liquid glass, color from wallpaper, light and dark) and **app icons** (original, themed or tinted by your wallpaper).
- **Home layout:** icon size, row spacing, dock geometry, Home apps, and the widgets on the visible page.
- **The island:** the island's on/off, everywhere mode and size, its style and theme files, the timer, live activities, audio and Bluetooth alerts, navigation, and which apps may use it.
- **Notifications & privacy:** notification access, badges, how much a new notification's card shows, hidden apps, Focus, and what every permission can see (the permission ledger).
- **Gestures & feel:** app names, the upper-right status display, pull-down and right-hand swipes, the control panel's tiles and shortcuts, haptics and sounds.
- **Search:** the Google button, suggestions, and contacts.
- **News feed:** your own headlines on My feed.
- **Keyboard:** the Uno Keyboard's suggestions, autocorrect, haptics and one-handed mode.
- **Backup & about:** save or restore your layout and settings, updates, and help & setup.

**Home layout** (Launcher settings › Home) switches the phone screen between Uno's **Side dock** and **iOS**: a strict iPhone grid with widgets in Small, Medium and Large, the dock along the bottom and Search above it. On the iOS layout, hold empty space to start editing; **Edit** at the top left adds a widget or apps and customizes the look, and widgets can be removed with their **−**. **Clear glass** (Appearance) makes Home's glass clear with a bright edge.

**Edit Home** works like iOS's jiggle mode. Long press empty space and choose **Edit Home** (an app's options have it too). Icons wiggle and carry a **−** badge. Drag any icon at once, without a long press, to any free cell: free cells show as faint squares and the one under your finger fills in, and a drop that just misses a cell lands in the nearest one. Tap **−** to take an app off Home (it stays in All apps). The **+** at the top left adds apps or a widget; **Done**, or Back, leaves. Dropping one app on the middle of another still makes a folder.

After a layout edit, **Undo last layout change** appears in Launcher settings. It covers the latest supported layout change, so use it before making another edit.

## Apps, folders, and the dock

Hold an app, then drag it to an empty cell, another page, or a vacant dock position. Neighboring Home icons move aside when possible. Pause at the left or right screen edge while holding to turn a page; dragging at the end can create another Home page.

Dragging between Home and the dock moves the shortcut instead of duplicating it. The dock holds four apps. When it is full, Uno Launcher shows **Dock full • Move an app out first** and rejects a new arrival; it never evicts an app automatically. Existing dock apps can still be reordered. Drag a Home or dock shortcut to **Remove** to remove the shortcut without uninstalling the app.

Long press and release an app for options such as **Move on Home**, **Create folder**, **App info**, or **Remove from Home**. **All apps** remains the complete installed-app catalog even when a shortcut is removed.

If Android exposes a managed profile, **All apps** shows **Personal** and **Work** filters. A paused profile shows **Work apps are paused** and **Turn on work apps**. Availability and cross-profile widget access remain controlled by the profile administrator.

## Widgets

Widgets work as they do on a Pixel.

**Adding.** Long-press an empty spot on Home and choose **Widgets** (or **Add widget to this page** in Launcher settings, **Add a widget** during setup, or **Widgets** in an app's or a widget's menu). The sheet shows **Suggested** widgets, then every app that has widgets, Uno Launcher among them; tap an app to open its widgets. Search finds a widget by its name or its app's, and **Personal** and **Work** are tabs when both exist. Tap a widget to select it and tap **Add**: it goes into the first empty space (the spot you pressed if it fits there, else the first room on that page or the next), the sheet closes, and the widget springs in. **Widget added · Undo** shows for eight seconds, and removing a widget shows **Widget removed · Undo** the same way. You can also hold a widget in the sheet and drag it where you want it. Android may ask you to allow the binding, and some providers open their own setup screen first.

**Editing.** Hold a widget: a menu opens with **Customize**, **Widgets** (that app's other widgets), **Widget settings** (when the app has them), **Edit Home Screen** and **Remove Widget**. Let go without moving and a resize frame comes round the widget, with a handle on each edge; drag one to make the widget wider, narrower, taller or shorter, a cell at a time (on the iOS layout, between the iOS sizes). Icons in the way move aside, the frame turns red when a size won't fit, and a tap anywhere else (or Back) ends it. With TalkBack the frame offers Wider, Narrower, Taller and Shorter. Hold and drag instead to move the widget, across cells or pages, or onto **Remove**.

**Customize** keeps the widget in view at the top, changing as you choose, with three tabs. **Look** has its look, colour and lettering, the tile it sits on (Card, Frosted, Glass, Hyper Glass or No tile; an inflated widget also has its Plate) and its shape, each shown as a small picture, and **Reset look**. Where a shape can't be chosen, it says why. **Size** has the sizes as little grids (on the iOS layout) or **Resize on Home** and the cell steppers. **Arrange** has the page, the stack and the app's widget settings. **Replace** and **Remove** are always at the bottom.

**More of Uno's widgets.** **Stopwatch** (tap to start and pause; it keeps time while the phone sleeps), **Habit** (tap when today's done; it counts the streak and shows the week), **Water** (glasses today toward a goal), **Breathe** (a minute of box breathing), **Year in dots** (a dot for every day of the year), **Dice** (two dice, tap to roll), **Storage** (how full the phone is; tap for storage settings) and **Torch** (the phone's light). None needs a permission.

**Opening.** Tapping one of Uno's widgets opens what it is about: the clocks open the Clock app, Date, Month, Day progress, Glance and Year in dots open your calendar, the batteries open battery usage and Storage opens storage settings, the window growing out of the widget. Widgets that do something when tapped (Counter, Note, Checklist, Countdown, Photos, Screen time, Next alarm, the media player, and the Stopwatch, Habit, Water, Breathe, Dice and Torch) keep doing it; ones with nothing to open open Customize. App widgets open what their app chose.

Scrollable Android widgets keep their native vertical scrolling when the touch begins on scrollable provider content. A horizontal swipe can still change Home pages. Hold still before moving when you intend to pick up the widget.

## Background and appearance

In **Appearance**, **Choose a photo** creates a private preview. It does not replace the current launcher background until you choose **Apply**; **Cancel** keeps the committed background. If selection is interrupted, choose **Resume** or **Cancel**. Recovery has been checked for activity recreation and a completed private preview file, but an interruption during the earlier decode step may require selecting the photo again.

**Built-in background** offers seven of the launcher's own drawn backgrounds, shown whenever no photo is chosen, each with a day and a night version that follow your light or dark setting: **Uno dunes** (the original), **Deep dunes** (the same three dunes with glowing ridges and grain), **Dune glass** (lit, hazy dunes), **Dune range** (soft slopes under hazy mountains, closer to a photograph, with stars at night), **Dune bloom** (glossy rounded domes in soft focus), **Dune flow** (dark, grainy light trails) and **Molten metal** (abstract dunes poured in liquid metal for OLED: glowing rims on the crests, deep black mirror bodies, vivid light pooling in the troughs — silver and cyan by day, copper by night). The night versions fade to pure black at the very top, so the camera cutout disappears and the island rises out of the dark. **Preview Android wallpaper** opens Android's separate wallpaper preview. It does not change Uno Launcher's **Launcher background**. **Remove photo** clears the selected launcher background and returns to the chosen built-in background.

**Folders** lists the pictures in folders you add with **Add Folder**, which opens Android's folder picker (Pictures/Wallpapers, Downloads, a memory card). Tap a picture to frame it and choose **Done**, as with a photo. Uno can read only the folders you add, and only the pictures directly in each (the first 60, by name); **Remove Folder** gives that access back. It needs no storage permission.

Appearance choices are **Light**, **Dark**, **Follow system**, and **Sunrise / sunset**. Sunrise/sunset accepts coordinates through **Use this place**, or requests approximate location only when you choose **Use device location**. If location is unavailable, Uno visibly falls back to the system theme. **Clear location** removes saved coordinates; Uno Launcher does not request location in the background.

## The island in place of Android's pop-ups

Do Not Disturb hides Android's pop-up notifications, but it silences them too. **Island settings → Notifications → Replace Android's Pop-ups** hides only the pop-ups: the island shows each notification instead, and the phone still rings, dings and vibrates as it would. The status-bar icon and the shade are unchanged, so leave Do Not Disturb off.

It needs three things, and the Pop-ups group under the switch says which is missing:

- **Show Notifications** on, and notification access.
- **Island → Over Other Apps** on, so the island is there in every app (otherwise a notification in another app would only sound).
- A one-time permission that Android has no switch for. With the phone connected to a computer over adb (USB, or wireless debugging), run the command the page shows (**Copy Command** copies it):

```
adb shell pm grant com.jake.duolauncher android.permission.WRITE_SECURE_SETTINGS
```

Uno turns the pop-ups off only while all of that holds, and back on as soon as it doesn't: the switch or the island's notifications turned off, notification access taken away, or the island no longer over apps. If you had pop-ups off before, Uno leaves them off.

A ringing call drops the island down with the caller, **Decline** and **Answer** (the phone app's own buttons), and stays down while it rings. Answer opens the phone app's call screen. If the card is swiped or tapped away, tap the island: the call is at the top with the same buttons. If the island has stepped aside (search, a settings sheet), the phone app's full call screen opens instead.

An alarm or a timer going off opens its own screen while the phone is unlocked, as Android does with pop-ups on (with them off, Android itself opens it only over the lock screen). Over an app you chose to hide the island over, a ringing call opens the phone app's call screen instead of the island's card. Until Home has started (just after Uno is updated or restarted), Uno leaves Android's pop-ups on, since nothing would hand notifications to the island yet.

A notification the island holds back (People Only, a chat that floods, an app quieted for never being opened, a second message within 15 seconds in one conversation) still sounds, with nothing on screen, as with "Pop on screen" off for an app in Android's settings.

Turn the switch off before uninstalling Uno. Otherwise the pop-ups stay off until you run `adb shell settings put global heads_up_notifications_enabled 1`. To take the permission back, run `adb shell pm revoke com.jake.duolauncher android.permission.WRITE_SECURE_SETTINGS`.

## Optional shade gestures

On Home, swipe down from the left 70% to open Notifications or from the right 30% to open Android's Quick Settings (choose "Android mode" in Gestures & feel; otherwise the right side opens Uno's control panel). This is off until you turn it on: Android only lets a launcher open those panels through an accessibility service. The first swipe explains exactly what the service can and can't do and offers **Open settings** or **No thanks**. **No thanks** is remembered, and the swipe then does nothing; pressing outside the prompt only hides it for now. You can enable the gestures later from **Backup & about → Help & setup**, and turn them off any time in Android Settings → Accessibility. The service only requests the system panel actions; it can't read your screen or see other apps.

## Layout backup

Open **Backup & about → Backup**, choose **Save**, and select a document destination. Choose **Restore** to select a backup, inspect **Review restored layout**, then choose **Restore** again. **Cancel** leaves Home unchanged.

Backups contain Home and dock positions, folders, widget descriptions and spaces, layout presets, labels, search behavior, and status settings. They include the unfolded-only workspace. They do not include the selected background photo or live Android widget bindings. After restore, provider widgets keep their saved space but require **Reconnect**; unavailable apps leave empty positions, and work-profile entries may need manual placement. Review a backup before sharing because it can expose app names, folder names, and profile metadata.


## Dragging, folders and the widget library

Icons and widgets go where you drop them, gaps and all, as on a Pixel. Drop an app on another and only that one steps aside, to the nearest empty cell; the rest of the page stays put. To make a folder instead, hold the app over the middle of the other for a moment, until it grows, then let go. An app dropped on a widget lands in the nearest free cell beside it, and a widget dropped where it would overlap another settles in the nearest room within a couple of cells. **Large folders** (widget picker, Uno widgets: 2 × 2, wide 2 × 1 and tall 1 × 2) show their apps on Home so each launches with one tap; tap one, then **Choose folder apps**.

The widget picker's **Uno widgets** are drawn by the launcher itself with no permissions: **Battery**, **Month**, **Day, month and year**, **Moon phase**, **Countdown**, **Note**, **Counter**, **Timers** (starts the island timer) and **Sunrise and sunset** (for the place you set in Appearance). Countdowns, notes and counters keep what you type in the app's private storage, and layout backups carry it.
