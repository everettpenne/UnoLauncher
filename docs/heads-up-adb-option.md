# Option on record: turning Android's pop-ups off with one adb command

Status: **not used.** Uno takes the per-app route instead: an app's "Pop on screen" switch is turned off, and Uno avoids showing its card on top of Android's. This file records the other option, in case it is wanted later.

## The option

Android has one global switch for drop-down notification pop-ups ("heads-up"). Turning it off stops every pop-up and keeps each notification's sound and vibration. The island can then be the only thing that drops down.

Turn pop-ups off:

```bash
adb shell settings put global heads_up_notifications_enabled 0
```

Undo (pop-ups back on):

```bash
adb shell settings put global heads_up_notifications_enabled 1
```

Turn wireless debugging off afterwards.

The setting belongs to Android, not Uno. It stays through Uno updates, reboots, OS updates and uninstalling Uno. Only a factory reset, or the undo command, clears it.

## What was tested (emulator, Android 16, 2026-11-29; not GrapheneOS, not a phone)

- **Pop-ups on:** a text message played its sound and vibration, and Android's pop-up showed.
- **Pop-ups off:** a text message played its sound and vibration, and no pop-up showed. The notification stayed in the status bar and the shade.
- **Pop-ups off, phone unlocked, incoming call:** no pop-up and no full call screen. SystemUI logged `FSI suppressed: no HUN or keyguard`. The call could only be answered from the shade.

## Why it wasn't chosen

- **Calls lose their pop-up.** On an unlocked phone, a call from the phone app, Signal or any other app shows nothing on screen unless Uno's island shows it.
- **Alarms and timers too.** On the emulator a Clock timer going off showed nothing on an unlocked phone (SystemUI logged the same `FSI suppressed` line); alarms use the same path but weren't tried.
- **No safety net.** If Uno stops working or is uninstalled, pop-ups stay off for everything until the undo command is run from a computer.
- **All or nothing.** It can't be set per app or per kind of notification.

## The variant with a permission, also rejected

Uno could flip the switch itself, and turn it back on when the island can't stand in. That needs this, once:

```bash
adb shell pm grant com.jake.duolauncher android.permission.WRITE_SECURE_SETTINGS
```

That permission lets an app silently change almost any of Android's Secure and Global settings. That includes turning on accessibility services and notification listeners, and changing the keyboard. It survives updates under Uno's signing key and never appears on the app's permission page. Too much to hand over for one setting, especially on GrapheneOS.

To take it back:

```bash
adb shell pm revoke com.jake.duolauncher android.permission.WRITE_SECURE_SETTINGS
```
