# Writing an Uno widget

Uno's own widgets (Battery, Month, Moon phase and the rest) are drawn by the launcher itself. This is everything you need to add one without touching anything else. For how the whole project is organised, see [Working together](working-together.md).

## What a widget is

- **A file** in `app/src/main/java/com/jake/duolauncher/widgets/`, named `<Name>Widget.kt`, in the package `com.jake.duolauncher.widgets`. It holds the widget's face (a `@Composable` taking `slot: Int` and `onOptions: () -> Unit`) and any helpers only it uses. Call `onOptions` for a tap that has nothing of its own to do: on Home it opens the app your widget is about when `WidgetOpen.target` (`widgets/WidgetOpen.kt`) names one (add yours there), and Customize otherwise.
- **One line** in the registry, `widgets/UnoWidgets.kt`: an id constant and an `UnoWidgetDef(...)` entry. The widget picker, Home, layout backup and restore all read that list, so nothing else needs to change.
- **Logic in plain functions** (calendar maths, moon phase, progress, formatting) that a JVM unit test can call. Put it in your widget file, or in `widgets/UnoWidgetLogic.kt` if another widget could use it. The face then only draws.

Copy the smallest existing widget (`NoteWidget.kt` or `ProgressWidget.kt`) and change it.

## The rules

1. **No permissions, no network.** A widget draws from the date, the battery level, what the person types into it and, for the Next alarm widget, the one answer Android gives about the next alarm (no permission needed), and nothing leaves the phone. That is a promise the project makes to its users; a widget that needs more is a different kind of thing and needs the owner's decision first.
2. **Take the id you were given, and never reuse one.** Ids are negative integers; the library starts at -20 and its last id today is -50 (the Assistant), so the next free id is **-51**. Saved layouts and backups store the id, so an id that is removed or reused would show the wrong widget (or none) on someone's Home screen. **Ask for an id in the issue before you start**: two people picking the next free number at the same time is how two widgets end up with one. `UnoWidgetRegistryTest` fails if an id is repeated, positive, or a shipped one disappears.
3. **Keep what the person types in `WidgetData`** (`WidgetData.get/set(slot, field, value)`). It is saved, pruned when the widget leaves Home, and included in settings backups automatically. Do not open your own preferences file.
4. **Use the shared look.** Colours come from `LocalGlassInk.current` (so a widget reads on light and dark glass), corners from `Corner`, and the title row from `CardTitle`. Type comes from `WidgetType`: the one big number a small widget is about is `WidgetType.hero` (40 sp, in the ink: the accent is the header's), a big time is `WidgetTime` (34 sp, its AM or PM small), a word beside the number is `WidgetType.unit` on its baseline, and the supporting line is `WidgetType.caption`. `WidgetFamilySheetInstrumentedTest` draws every widget side by side in light and dark, to check a new one against the rest. Do not hard-code colours that ignore the theme. **A widget's menu is a `GlassDialog` built from the glass kit** (`GlassButton`, `GlassChips`, `GlassSwitchRow`, `GlassRow`, `GlassTextField`); do not use Material's `AlertDialog`, `Switch` or `FilterChip`. The table and rules are in [design.md](design.md#building-menus-the-glass-ui-kit-appearanceglassuikt).
5. **Never ask Android a question while drawing.** A player, the package manager, the audio service and similar are binder calls that can stall for seconds, and while drawing that freezes Home. Read what you need on a background thread, or from a value the launcher already holds (`NowPlaying` carries the position, speed and duration for this reason), and draw from that.
5b. **No ticking faster than you need.** Use `rememberNow(periodMs)` and pick the slowest period that still looks right (a minute for a clock, an hour for a date). A widget that wakes the phone every second is a bug.
6. **Do not depend on another widget's file.** Shared helpers live in `WidgetHelpers.kt` and `UnoWidgetLogic.kt`.
7. **Keep it small.** A widget that needs hundreds of lines is two ideas.

## Families and faces

Widgets that are alternates of one another are one widget to the person: a **family** (`widgets/WidgetFamilies.kt`) such as Clock (Card, Analog, Big Type) or Calendar (Date, Month, Year in Dots, Progress). The picker lists the family once, by its first face (its **leader**, which is the one placed), under the family's name and blurb; a search for any face's name or any member's old registry name ("analog", "water") still finds it. Customize › Look › **Face** switches between the faces.

A face is still a widget with its own id, registry line and file. Switching a face **retypes** the placed widget: `LauncherModel.retypeWidget` changes its id to the sibling's and keeps everything else (its `WidgetData`, persona, tile, shape, look, place and size); a stacked widget is retyped with `WidgetStacks.retype`, which rewrites its member code and keeps its slot and page. So every rule keyed by id (what a tap opens, `WidgetLookRules`, `WidgetShapeRules`, `WidgetStyleRules.defaultFor`, backups, the assistant) needs nothing special. A family member is named by its family everywhere (`WidgetNames`, `widgetLabel`), its face's name beside it where there is room.

To add a face to a family:

1. Write the widget as any other (its own file, a new id, a registry line), with a label in title case that a search would use (its old name if it had one).
2. Add a `WidgetFace(id, R.string.widget_face_<name>, "<Name>")` to its family in `WidgetFamilies.all`, and the string to `strings.xml`; mention the face in the family's blurb (`widget_family_<family>_blurb`). The leader stays first unless the owner decides otherwise: changing it changes what the picker places.
3. Read the same `WidgetData` fields as its siblings only where they mean the same thing to the person (a face switched in place reads what the last face wrote).
4. `WidgetFamiliesTest` checks every member is in one family only and is a real widget, the names match `strings.xml`, and the picker hides non-leaders.

**Never remove or reuse an id**, a family member's included: a saved layout, a stack or a backup may hold any face. Hiding a widget from the picker is done by the family (`WidgetFamilies.hiddenFromPicker`), never by unregistering it. The next free id is **-51**.

## Persona and typefaces

Each widget page has a **persona** (`widgets/WidgetPersona.kt`), set in Customize › Look: a typeface for its figures (with sliders for
the face's axes), a colour, whether its title shows, and whether its figures are lively. WidgetSlot provides it as
`LocalWidgetPersona`, and the shared helpers follow it, so **use the helpers and your widget gets the persona for free**:

- big figures: `WidgetType.number(size)`, `WidgetType.hero` and `WidgetTime` draw in the persona's typeface (a figure you measure
  outside composition, in `remember {}`, takes `WidgetType.numberStyle(size, LocalWidgetPersona.current)` read outside the block);
- the one colour: `widgetAccent(fallback)` returns the persona's colour first; keep passing it through `CardTitle` or
  `WidgetType.legibleAccent` so it stays readable on pale glass;
- the title: `CardTitle` hides itself (keeping its space) when the persona turns the title off;
- moving figures: `LivelyFigures(text, style)` draws text figure by figure, in tabular cells, hopping on a touch and when the text
  changes; it stays still when the persona's Lively Figures is off or Android's animations are off.

The typefaces are in `widgets/WidgetTypefaces.kt`: `WidgetTypefaces.available()`, `find(key)`, `family(key, axes)` for Compose and
`typeface(context, key, axes)` for a Canvas. Their keys are saved, so never rename one. A face that sets its own type (a clock dial)
can ask `WidgetType.personaFamily()` and use it when it is not null. Do not draw big figures with your own `fontFamily`, colour them
with a raw `WidgetColors` value, or draw your own title row: the persona would not reach them.

## The picker previews your widget

The widget picker draws each Uno widget's **real face** as its preview, at the size it will have on Home, so what the person taps is what they get. Your face is drawn in a "preview" with two differences, and a good widget needs nothing special for either:

- **It cannot be tapped.** `GlassCard` ignores its click in a preview, and the sheet puts its own tap (select, then Add) on top. Anything else you make clickable inside a preview is covered by that tap too.
- **Its data is a sample.** Read your data through `WidgetData` as usual: in a preview, slot numbers are the reserved preview slots, `WidgetData.get` answers from `PreviewSamples` (add your widget's sample fields there, e.g. a note's text or a counter's count), and `WidgetData.set` is ignored, so a preview never saves anything.

If your face shows something that comes from the phone rather than from `WidgetData` (the next alarm, the person's place, what is playing, their photos), check `LocalWidgetPreview.current` and show a plausible sample instead of an empty state: a preview that says "No alarm set" or "Nothing playing" tells the person nothing about the widget. `NextAlarmWidget`, `SunWidget`, `PhotosWidget` and `MediaPlayerWidget` are the examples. The look follows the widgets' shared palette in `WidgetStyle.kt` (`widgetAccent`, `WidgetColors`): one splash of colour per widget, the wallpaper accent when the person has turned that on.

## What to hand in

A pull request that contains:

- the widget file, the registry line, and your tests (a JVM test for every non-trivial rule, in `app/src/test/java/com/jake/duolauncher/`, in the style of `UnoWidgetLogicTest.kt`);
- a **screenshot** of the widget on Home, on sample data, in light and dark if you can;
- a line saying what you ran. The minimum is:

```sh
./scripts/gradle.sh :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

CI runs the same thing and must be green before the owner reviews.

## What not to touch

Anything outside `widgets/`, the registry line and your tests. In particular: `AndroidManifest.xml`, the Gradle files, `.github/`, `scripts/`, `PRIVACY.md`, the updater and backup code. A change there is not a widget change; open an issue and talk to the owner first. These files are owned in `.github/CODEOWNERS`, so the owner is asked to review them automatically.

## Checking it by hand

Build and install the debug app on an emulator or a spare phone, long-press empty space on Home, choose **Widgets**, pick yours from **Uno widgets**, and check: it places, it resizes, it survives rotating the phone and restarting the app, it looks right on light and dark glass, and removing it and undoing brings it back. For a widget with typed data, also make a backup (Launcher settings, Backup) and restore it.

## Contributor checklist

Work through this in order. Each box is something a reviewer will look for, so ticking it yourself first makes the review short.

### 1. Before you start

- [ ] There is an **issue** for the widget that says what it shows and how it behaves, and it names the **id** you were given. Do not start without one: two people picking the next free number is how two widgets end up with one.
- [ ] The widget needs **no permission, no network, and no new kind of stored data.** If it does (Bluetooth, contacts, location, photos from the library, anything that asks Android for access), **stop and ask the owner first.** That is a decision about what the app is allowed to do, not a widget change. The manifest, the permission ledger in the settings, `PRIVACY.md` and the consent wording all change with it, and those belong to the owner.
- [ ] You have your **own working copy**: a fork, or a `git worktree` on a branch, never someone else's checkout. Branch from the latest `main`.

### 2. While you write it

- [ ] One new file, `widgets/<Name>Widget.kt`, plus tests. Nothing outside `widgets/` except the registry line and your tests.
- [ ] **Write the registry line last.** Until it is there nothing can place your widget, so a half-finished file cannot affect anyone and the project keeps compiling.
- [ ] Every non-trivial rule is a plain function with a JVM test, in `app/src/test/java/com/jake/duolauncher/`. Faces only draw.
- [ ] Colours come from `LocalGlassInk`, corners from `Corner`, the title row from `CardTitle`. It reads on light and dark glass.
- [ ] It redraws as rarely as it can (`rememberNow` with the slowest period that looks right).
- [ ] Typed data goes through `WidgetData`, never your own preferences file.
- [ ] You have not touched `AndroidManifest.xml`, the Gradle files, `.github/`, `scripts/`, `PRIVACY.md`, the updater, backup, or the island.
- [ ] **Keep it compiling.** Never push code that does not build to a branch others pull from. If you need to share unfinished work, open a **draft** pull request.

### 3. Before you open the pull request

- [ ] `./scripts/gradle.sh :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` passes, with no new warnings.
- [ ] On an emulator or a spare phone: it places from **Widgets → Uno widgets**, resizes, survives **rotating the phone and restarting the app**, and **removing it and undoing** brings it back.
- [ ] If it keeps typed data: make a backup (Launcher settings → Backup) and restore it; the data comes back.
- [ ] Screenshots on **sample data only**, light and dark, in the pull request.
- [ ] You have **rebased on the latest `main`**, and `UnoWidgetRegistryTest` still passes (it fails if an id is repeated, positive, or a shipped one is missing).

### 4. In the pull request

Say what it shows, which id it uses, what you ran, and what you did not test. The owner will answer within a few days; small, single-widget pull requests are merged first. Do not bundle other changes in.

### 5. After it is merged

- [ ] Delete your branch. The widget ships with the next release; the owner writes the release notes and lists it in the README.
- [ ] If you find a bug in it later, open an issue with the version and a screenshot, and do not reuse or renumber the id.

### Keeping the whole project buildable while several people write widgets

- One widget per branch, one branch per person; a branch that does not compile stays on its author's fork.
- The registry (`widgets/UnoWidgets.kt`) is the only file several widgets touch, and each adds one line, so conflicts are a trivial merge: keep both lines.
- If you want to try someone else's unfinished widget, check out their branch in a separate worktree; do not copy their files into yours.
- If two people need the same helper, put it in `widgets/WidgetHelpers.kt` in its own small pull request first.

## Working as the widget lane (a person or an agent working in parallel)

One person or agent can own widgets while another works on the launcher's larger architecture. This is what keeps the two from colliding.

**Separate working copies.** Never share a checkout. Run `scripts/widget-worktree.sh` once; it creates `../uno-widgets` on branch `widgets/work` from `origin/main`. Everything below happens there. Do not touch `main` locally, and do not build in the other person's directory.

**The lane.** The widget lane may change only: `widgets/`, widget tests (`*Widget*Test.kt`, `PhotoGallery`/`WorldClock` tests) and widget emulator tests, and this file. `scripts/check-lane.sh widgets` lists anything else you changed and fails; `scripts/widget-check.sh` runs it first. Everything else, including the manifest, `PRIVACY.md`, the permission ledger, Home, the island, backup, `scripts/`, `.github/`, version numbers, release notes and `CHANGELOG.md`, belongs to the launcher lane. If a widget needs a change there, write it down in the pull request or an issue and stop; do not make it.

**Never release.** Do not bump a version, tag, or write release notes. Open a pull request (or leave the branch pushed) and say what is in it; the launcher lane batches widget work into releases.

**Ids.** The launcher lane hands out widget ids. Ids used so far: -20 to -32 and -34 to -50 (shipped). **-33 is reserved** for a held-back Device battery widget (it needs a Bluetooth permission, so it is not shipped). The next free id is **-51**; ask before taking it so two widgets never share one.

**The loop.** `scripts/widget-check.sh` (lane check, widget unit tests, debug build) while you work; `scripts/widget-check.sh --full` (adds lint and the whole unit suite) before you push. Keep to rules that a JVM test can check. If you need to see the widget, build the debug app on an emulator **you** started (an emulator is one device: two people installing the app on it overwrite each other, so the launcher lane keeps `emulator-5554` and the widget lane starts a second one on another port, `emulator -avd <name> -port 5556`, and runs `ANDROID_SERIAL=emulator-5556`).

**Staying current.** `git fetch && git rebase origin/main` before you start each piece of work and before you push. The one file both lanes edit is `widgets/UnoWidgets.kt` (a line per widget, plus the `UnoWidgetRegistryTest` set of shipped ids); keep your change to your own lines and a rebase stays trivial.

**Tell the truth about testing.** Say what you ran and what you did not. An emulator test that draws a real image beats reasoning about code: a Photos widget once shipped drawing nothing because a null from a size-only decode was read as a failure.
