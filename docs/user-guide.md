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

- **Appearance › Look:** one look for the whole launcher. **Standard** is Android's: panels, menus, folders, the feed and the App Library are plain cards, and Home's dock, page dots and search pill are clear glass; widgets are cards. **Frosted** is iOS's frosted glass everywhere, with frosted widget tiles. **Hyper** is Uno's hyper glass (nearly clear panes with grain), hyper glass widget tiles and Hyper Glass icons. A widget's own tile and an icon style you choose (Themed, Tinted, Dark) are kept. **Reduce Transparency** draws every panel and widget as a plain card, which is lighter work for the phone. Widget Tiles sets what Home's widgets sit on, to mix looks.
- **Appearance:** **wallpaper & glass** (launcher photos, Android wallpaper, liquid glass, color from wallpaper, light and dark) and **app icons** (original, themed or tinted by your wallpaper, dark, or Hyper Glass). Hyper Glass puts each app's picture inside a crystal-like glass: sharp in the middle, bent and pooled towards a bevelled edge, with a thin blue fringe where the light splits. Its looks are White on Black and Black on White (the same glass with picture and card swapped), App Colors on Black, App Colors on White, App Colors on Clear, White on Clear and White on Accent.
- **Home layout:** icon size, row spacing, dock geometry, Home apps, and the widgets on the visible page.
- **The island:** the island's on/off, everywhere mode and size, its style and theme files, the timer, live activities, audio and Bluetooth alerts, navigation, and which apps may use it.
- **Notifications & privacy:** notification access, badges, how much a new notification's card shows, hidden apps, Focus, and what every permission can see (the permission ledger).
- **Gestures & feel:** app names, the upper-right status display, pull-down and right-hand swipes, the control panel's tiles and shortcuts, haptics and sounds.
- **Search:** the Google button, suggestions, and contacts.
- **News feed:** your own headlines on My feed.
- **Keyboard:** the Uno Keyboard's suggestions, autocorrect, haptics and one-handed mode.
- **Backup & about:** save or restore your layout and settings, updates, and help & setup.

**Home layout** (Launcher settings › Home) switches the phone screen between Uno's **Side dock** and **iOS**: a strict iPhone grid with widgets in Small, Medium and Large, the dock along the bottom and Search above it. On the iOS layout, hold empty space to start editing; **Edit** at the top left adds a widget or apps and customizes the look, and widgets can be removed with their **−**. **Clear glass** (Appearance) makes Home's glass clear with a bright edge.

**Edit Home** works like iOS's jiggle mode. Long press empty space and choose **Edit Home** (an app's options have it too). Icons wiggle and carry a **−** badge. Drag any icon at once, without a long press, to any free cell: free cells show as faint squares and the one under your finger fills in, and a drop that just misses a cell lands in the nearest one. Tap **−** to take an app off Home (it stays in All apps). The **+** at the top left adds apps or a widget, and **Undo** beside it (once you have changed something) takes back the last change; **Done**, or Back, leaves. Dropping one app on the middle of another still makes a folder.

**Resizing by the corner.** In Edit Home every widget and every folder has a small arc at its bottom-right corner. Drag it to make the thing bigger or smaller, a cell at a time: the frame follows your finger the whole way (past what fits it stretches a little and springs back), Home re-flows as you drag (the icons beside it step out of the way, and what is on it re-lays itself for the new size), and the size stays when you let go. A folder dragged out past one cell becomes a **large folder**, drawn on the icons' own grid: a 2 × 2 one holds three full-size apps where Home's icons would sit and a small cluster of the rest in the fourth place, a row or a column packs them closer, and its name sits underneath like an app's. Drag a large folder back down to one cell and it is a folder again, with the same apps in the same order. A large folder can be carried anywhere on Home like a widget.

**Folder menu.** Hold a folder (small or large): **Rename**, **Edit** (its apps), **Ungroup apps** (the folder goes and its apps take its place and the free cells after it) and **Remove folder** (it leaves Home; its apps stay in the App Library). A widget only takes the sizes its app allows. Growing into another widget or large folder pushes it to the nearest place where it fits; where nothing can move, the corner stops at the biggest size that fits.

**App Library categories.** With categories on, the App Library shows each category as a tile, two across, drawn like a 2 × 2 large folder. Tap a tile to open that category's list (**Categories** takes you back). Hold a tile and drag it to put it elsewhere; the other tiles make room, and the order is kept. Drag it to the left edge and Home opens: let go and it lands as a 2 × 2 large folder of that category's apps (up to 24).

**Moving.** A picked-up icon lifts from where it sat and settles just above your finger; a folder is carried as its own tile. The icons in a row make room once your finger rests over a spot for a moment, so passing over a row on the way somewhere does not send them all sliding, and an icon never swaps back and forth with its neighbour while your finger is held still on the line between them. Folders and widgets glide to their new places as the icons do.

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

**Changing the wallpaper.** Appearance shows Home as it is now, with **Change Wallpaper** under it. That opens **Wallpapers**, laid out as a Galaxy's wallpaper page is: **Gallery** (any picture on your phone), then Uno's own collection in rows that scroll sideways (**Featured**, **Graphical**, **Film**, **Glass**, **Scenes and collages**, **Glitch**), then **Dunes** (the drawn scenes) and any folders you have added. Tap a picture to see it full screen with Home's icons over it. There you can swipe for a style, pinch to frame it, blur it, adjust it, hide the icons, and choose with the lock button whether Android's own Home and lock screen get it too; the pill under the style's name says where **Done** will put it. Nothing changes until Done. Back on Appearance, **Edit Wallpaper** reopens that screen for the picture in use, and **Remove Wallpaper** goes back to the dune scene. The collection's pictures are in the app, so nothing is downloaded; the photographs some are made from are credited in the app's licences (Uno-wallpapers-CREDITS).

**Icon Colour.** With **White on Accent**, **Themed** or **Tinted** icons, App Icons has an **Icon Colour** group: **Automatic** (the launcher's accent, as before) and up to eight suggestions, five from your wallpaper and the rest from Android's own colours. **More Colours** opens a grid of presets and two strips, hue and tone, to mix any other. A very light colour is deepened a little under white pictures so they stay readable.

**Shapes in a stack.** A square widget stack can have shapes too, one for each of its widgets: open the stack's **Customize** and choose under **Shapes**, where each widget of the stack has its own row (an app's widget draws its own background and has none). The stack takes the shape of the widget it is showing and morphs from one to the next as you swipe through it. A single widget morphs the same way when you change its shape. Shapes need Appearance › Style at Balanced or Expressive.

**Playful clock styles.** The Lock Screen clock widget's editor (tap the clock) has three more typefaces: **Bubble** (a puffy face), **Pixel** (Uno Pixel, Uno's own blocky pixel face) and **Stacked** (the hour over the minutes in two tones, the figures leaning a little). Their figures hop when you touch the clock and when the minute changes. **Pixel** is also a display face wherever Uno offers one (the island's headline type).

**The Assistant widget.** A small dithered creature that shows what the assistant is doing. Whenever the assistant is not in use it is asleep: a smooth, still, navy ball with its eyes shut. Now and then it takes a slow breath or lets off a few Z's, and once in a while it stirs, opens its eyes, blinks, looks about and goes back to sleep. Opening search or giving the assistant something to do wakes it. While the assistant works it is a ridged body whose ridges travel round it, with its eyes shut: its colour is the mood (blue listening while search is open, violet thinking, rose answering or acting, gold done, olive waiting for you, red when something went wrong, teal for the few seconds it stays up afterwards), the speed of the turn is how hard it is working, and the height of the ridges how urgent. When it turns to you (it has a question or needs a yes, a task is done, an answer is ready, something failed) it stops, smooths over and opens its eyes; a finished task, an answer or a failure is shown for twenty seconds, a question for as long as it waits, and then it sleeps again. Between one pose and the next it takes a turn: its eyes shut, its ridges rise and whirl once round it as its colours change, and it settles as what it is next. Tap it for a greeting and search. It also answers to what you do on Home, each for three or four seconds before it goes back to sleep: **tap it twice** to tickle it (it giggles and squirms, and search stays shut); **come back to its page** and it opens its eyes and looks one way and the other (at most every minute and a half); **start editing Home** and it starts awake, wide-eyed; **finish editing** and it sighs and smiles; **change the wallpaper** and it stares up at it. None of these interrupts it while the assistant is busy. Its **Customize** sheet has **Form**: the dithered **Creature**, or a smooth **Orb**: a flat disc of flowing fluid in two tones of the mood's colour, pale and vivid, with a soft, wandering boundary and fine streaks where they meet. The orb is the same animal: the same moods and colours, the same eyes, sleep, reactions and turns; its fluid flows as fast as the creature's ridges travel and is stirred as hard as they stand, and its rim ripples with them. On Android 13 and later the fluid is drawn by the graphics chip at the screen's own pixels, so the processor works out no picture at all (earlier versions get a small picture, smoothed); it is redrawn just as often as the creature. The sheet also has **Colours**: its own, the phone's Material You colours, or your wallpaper's (something going wrong is always red). To spare the battery it is not redrawn at all while it sleeps and nothing is changing; its sleeping clips and its reactions play at eight to ten pictures a second, it has fifteen only while the assistant is busy, and twenty for the second a turn takes. It moves only while Home is in front and the widget is on the screen; with Android's animations off it holds still and does not react.

**Dunes** (was Built-in background) offers seven of the launcher's own drawn backgrounds, shown whenever no photo is chosen, each with a day and a night version that follow your light or dark setting: **Uno dunes** (the original), **Deep dunes** (the same three dunes with glowing ridges and grain), **Dune glass** (lit, hazy dunes), **Dune range** (soft slopes under hazy mountains, closer to a photograph, with stars at night), **Dune bloom** (glossy rounded domes in soft focus), **Dune flow** (dark, grainy light trails) and **Molten metal** (abstract dunes poured in liquid metal for OLED: glowing rims on the crests, deep black mirror bodies, vivid light pooling in the troughs — silver and cyan by day, copper by night). The night versions fade to pure black at the very top, so the camera cutout disappears and the island rises out of the dark. **Preview Android wallpaper** opens Android's separate wallpaper preview. It does not change Uno Launcher's **Launcher background**. **Remove photo** clears the selected launcher background and returns to the chosen built-in background.

**Folders** lists the pictures in folders you add with **Add Folder**, which opens Android's folder picker (Pictures/Wallpapers, Downloads, a memory card). Tap a picture to frame it and choose **Done**, as with a photo. Uno can read only the folders you add, and only the pictures directly in each (the first 60, by name); **Remove Folder** gives that access back. It needs no storage permission.

Appearance choices are **Light**, **Dark**, **Follow system**, and **Sunrise / sunset**. Sunrise/sunset accepts coordinates through **Use this place**, or requests approximate location only when you choose **Use device location**. If location is unavailable, Uno visibly falls back to the system theme. **Clear location** removes saved coordinates; Uno Launcher does not request location in the background.

## Notifications on the island instead of Android's pop-ups

Do Not Disturb isn't needed to stop notifications showing twice. When Android drops a notification down from the top itself, the island leaves it to Android so the two never stack. To have the island show an app's notifications instead, turn off that app's own pop-ups; its sound and vibration stay.

**Island settings → Notifications → Pop-ups to Hand to the Island** lists the apps (and which of their notification kinds, such as "Incoming messages") that Android dropped down lately while the island would have shown them. Tap one to open that page in Android's settings, and turn **Pop on screen** off. From then on that kind of notification still rings and vibrates, sits in the status bar and the shade, and the island shows it. It leaves the list once one arrives without popping up.

To undo, turn **Pop on screen** back on in the same place (Android Settings → Notifications → App notifications → the app → that kind).

Leave calls and alarms alone. They're never listed, and they keep Android's own pop-up and full screen. While a call rings, the island's pill shows it, and opening the island shows **Decline** and **Answer**. If you have turned off the phone app's own call pop-up, the island drops down with the call and those buttons instead.

There is a stronger option that turns Android's pop-ups off for every app with one adb command: [docs/heads-up-adb-option.md](heads-up-adb-option.md). It's simpler, but calls, alarms and timers then show nothing while the phone is unlocked, and nothing turns the pop-ups back on if Uno stops. Undo it with:

```
adb shell settings put global heads_up_notifications_enabled 1
```

While Android's pop-ups are off for every app, the Pop-ups group says so and shows that command.

## Turned sideways

- **Home** keeps the dock on the right, whichever Home layout you use, with the status column above it and all four dock apps showing. The grid shrinks as a whole, but not below icons that are easy to read and tap. A phone held sideways is too short for all seven rows at that size, so the page scrolls: drag up or down on the grid to reach the lower rows (the edge fades where there is more). Swiping up for Settings, or down for the shade, works once the page is at its end. Pressing Home takes the page back to the top.
- **The island** stays on the camera however the phone is turned: it is the camera's cover. On its side it is the same pill turned with the phone, and nothing is written in it. Something live (music, a timer) makes it longer along the edge, as it is wider upright, with its glyphs turned with the phone too: the island looks on the glass just as it does held upright, and never pulls out sideways. To open the island, tap it or drag it inward from the edge; over the island that drag is the island's, not Android's Back gesture.
- **Notifications** drop from the top of the screen as a card in the launcher's look (Appearance › Look), on Home and over other apps, instead of opening the island. Tap the card to open the notification, or swipe it up to put it away; it also goes by itself. The rules that decide which notifications drop down are the same as upright (People Only, quieted apps, apps that pop up themselves). Turn-by-turn directions keep the island's large card, so the next turn can be read from a car mount.
- **Over full-screen apps** (video, games) the island and the notification cards now show sideways too, where they used to hide.

## Optional shade gestures

On Home, swipe down from the left 70% to open Notifications or from the right 30% to open Android's Quick Settings (choose "Android mode" in Gestures & feel; otherwise the right side opens Uno's control panel). This is off until you turn it on: Android only lets a launcher open those panels through an accessibility service. The first swipe explains exactly what the service can and can't do and offers **Open settings** or **No thanks**. **No thanks** is remembered, and the swipe then does nothing; pressing outside the prompt only hides it for now. You can enable the gestures later from **Backup & about → Help & setup**, and turn them off any time in Android Settings → Accessibility. The service only requests the system panel actions; it can't read your screen or see other apps.

## Layout backup

Open **Backup & about → Backup**, choose **Save**, and select a document destination. Choose **Restore** to select a backup, inspect **Review restored layout**, then choose **Restore** again. **Cancel** leaves Home unchanged.

Backups contain Home and dock positions, folders, widget descriptions and spaces, layout presets, labels, search behavior, and status settings. They include the unfolded-only workspace. They do not include the selected background photo or live Android widget bindings. After restore, provider widgets keep their saved space but require **Reconnect**; unavailable apps leave empty positions, and work-profile entries may need manual placement. Review a backup before sharing because it can expose app names, folder names, and profile metadata.


## Dragging, folders and the widget library

Icons and widgets go where you drop them, gaps and all, as on a Pixel. Drop an app on another and only that one steps aside, to the nearest empty cell; the rest of the page stays put. To make a folder instead, hold the app over the middle of the other for a moment, until it grows, then let go. An app dropped on a widget lands in the nearest free cell beside it, and a widget dropped where it would overlap another settles in the nearest room within a couple of cells. **Large folders** (widget picker, Uno widgets: 2 × 2, wide 2 × 1 and tall 1 × 2) show their apps on Home so each launches with one tap; tap one, then **Choose folder apps**.

The widget picker's **Uno widgets** are drawn by the launcher itself with no permissions: **Battery**, **Month**, **Day, month and year**, **Moon phase**, **Countdown**, **Note**, **Counter**, **Timers** (starts the island timer) and **Sunrise and sunset** (for the place you set in Appearance). Countdowns, notes and counters keep what you type in the app's private storage, and layout backups carry it.
