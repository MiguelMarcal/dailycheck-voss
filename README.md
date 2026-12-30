# DailyCheck VOSS

A private daily checklist for Android, for the small things you mean to do regularly and easily forget.

[![Download APK](https://img.shields.io/badge/Download-APK-2E7D5B?style=for-the-badge&logo=android&logoColor=white)](https://github.com/MiguelMarcal/dailycheck-voss/releases/latest/download/dailycheck.apk)

## What it's for

To-do apps are made for tasks you finish once. DailyCheck is for the ones that come back: drinking enough water,
stretching, watering the plants, putting the bins out on Thursdays, planning the day before work.

You make the list once and choose the days for each item. After that, the list starts fresh every day, reminds you of
what's still open, and remembers what you did. So it answers three questions:

- **What's left today?** The Today tab shows the day's items by category, such as Personal and Work. An item can have a
  reminder at a set time, and you can tick it off right from the notification. An optional daily summary lists whatever is
  still open.
- **Did I already do that?** Once it's ticked off, you know, and the reminder stays quiet.
- **Am I keeping it up?** The History tab has a calendar and streaks, for everything, one category or one item.

A list like this says a lot about your life, so it stays on your phone: no account, no internet access, encrypted
storage and an app lock.

## What is VOSS?

**VOSS** means **Vibe-coded Open Source Software**. It's a play on FOSS (Free and Open Source Software): the app was made
by describing what it should do to an AI, which wrote the code. The source is here so you can check what the app does
before you install it. See also [AdSkipper VOSS](https://github.com/MiguelMarcal/adskipper-voss).

## Install

Needs Android 9 or newer. Do all of this on the phone:

1. **Samsung only:** turn off Settings > Security and privacy > **Auto Blocker**. You can turn it back on afterwards.
2. Download **[dailycheck.apk](https://github.com/MiguelMarcal/dailycheck-voss/releases/latest/download/dailycheck.apk)** and open it. If asked, allow your browser to install apps.
3. Open **DailyCheck VOSS** and allow notifications.
4. Turn **Auto Blocker** back on, and turn off **Install unknown apps** for your browser. [Why?](#security)

Android may warn that the app or its developer is unknown, because DailyCheck is not on the Play Store.

## If reminders don't arrive

1. Open the app. If something on the phone blocks reminders, the Today tab says so and has a **Fix** button.
2. Allow DailyCheck to keep running in the background when it offers to. Samsung, Xiaomi and some other phones otherwise
   stop apps to save battery. On Samsung, also check that it isn't in Settings > Battery > Background usage limits >
   **Deep sleeping apps**.
3. In Settings, tap **Send a test reminder**, lock the phone and wait 10 seconds. The line below it shows when the next
   real reminder is due.

An item that is already ticked off, or not scheduled for that day, doesn't send a reminder. After a restart, reminders
start again once you unlock the phone.

Phones can still delay or block notifications, so don't make DailyCheck your only reminder for anything critical to your
health or safety.

## How reminders work

Android gets one alarm, for the next reminder. When it goes off, and also when the app opens, the data changes or the
phone is unlocked after a restart, [Reminders.sync](app/src/main/java/app/dailycheck/Reminders.kt) shows every reminder
that came due since the last check and sets the next alarm. So if an alarm is late or lost, its reminder still appears
later the same day.

## Security

What to know before you trust the app with your lists, and why it matters.

### Installing it

- **Only download it from this repo.** Anyone can change an APK and share it under the same name, and no app store has
  checked this one. If you got it from somewhere else, compare its SHA-256 with the one on the
  [release page](https://github.com/MiguelMarcal/dailycheck-voss/releases/latest).
- **Turn your phone's protections back on afterwards.** Auto Blocker and the "Install unknown apps" setting stop harmful
  websites and apps from getting other apps onto your phone. DailyCheck doesn't need them off once it is installed.
- **The download is a debug build.** A computer you have allowed to debug your phone over USB can read the app's data,
  even with the app lock on. Keep **USB debugging** off when you aren't using it, and never allow a computer you don't
  trust.
- **An AI wrote the code, and no security expert has audited it.** There may be mistakes nobody has noticed. Think twice
  before you put very sensitive things in your lists.
- **No automatic updates.** The app only changes when you install a new version, so security fixes don't arrive by
  themselves either. Check this repo from time to time.

### Your data

- **No internet permission:** the app can't send your lists online itself. It also has no ads, accounts or tracking.
- **Encrypted storage:** the data file is encrypted with a key that stays in the phone's keystore, so a copy of the file
  is useless on another device. It doesn't protect you on a rooted or infected phone, where other software may be able
  to act as the app.
- **The app lock is a door, not the encryption.** It asks for your fingerprint, face or phone PIN, but reminders have to
  read your lists while the app is locked, so the key doesn't depend on it. It stays open for 30 seconds after you leave
  the app, or 5 minutes while you choose a backup file. Without a screen lock on the phone, the app opens without asking.
- **Notifications show the item's name.** Anyone looking at your unlocked phone can see it, and so can apps and watches
  that you let read notifications. Set the phone to hide sensitive notifications on the lock screen and it only says that
  you have something to check off.
- **Screenshots are blocked,** and the app is blank in the recent apps list, so other apps and people can't easily see it.

### Backups

- **Use a long password.** Backups are encrypted with it (AES-256, with a deliberately slow key made from the password),
  but whoever gets the file can try passwords for as long as they like. The app accepts 6 characters; use more if you keep
  the file in the cloud.
- **A lost password can't be recovered,** because the app never stores it.
- **Make backups yourself.** The app is left out of Google's backups and phone transfers to keep your lists private. If
  you lose the phone or uninstall the app without a backup, your lists are gone.

### Permissions

| Permission | Why |
|---|---|
| Notifications | To show reminders |
| Exact alarms | To show them on time |
| Run at startup | To set the next reminder again after a restart |
| Biometrics and fingerprint | For the app lock. Android does the check; the app never sees your fingerprint or face |
| Ignore battery optimization | To ask you to let it run in the background. You decide |

It doesn't ask for your location, contacts, camera, microphone or files. For backups, it only gets the file you pick.

## Build

Needs JDK 21 and the Android SDK (platform 36).

```sh
./gradlew assembleDebug        # build the app
./gradlew testDebugUnitTest    # run the tests
```

## License

Copyright (C) 2026 MiguelMarcal. Licensed under the [GNU GPL v3.0](LICENSE): you can use, change and share this app, but
if you share your own version, you have to share its source code under the same license.
