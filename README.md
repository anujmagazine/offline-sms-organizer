# Offline SMS Organizer

[![Build](https://github.com/anujmagazine/offline-sms-organizer/actions/workflows/build.yml/badge.svg)](https://github.com/anujmagazine/offline-sms-organizer/actions/workflows/build.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

A private SMS app for Android that works fully offline. It was built to replace Microsoft SMS Organizer, which is
being retired. It sorts your messages, makes OTPs easy to copy, warns about scams and tracks bills. Everything stays
on your phone: the app has **no internet permission**, no accounts, no analytics and no ads.

It's tuned for India (DLT sender IDs, Indian bank SMS, Indian scam patterns), but works with any SMS.

> Not affiliated with or endorsed by Microsoft. "SMS Organizer" is mentioned only to describe what this app replaces.

**Contents:** [Features](#features) · [Requirements](#requirements) · [Quick start](#quick-start) ·
[Preview mode vs default SMS app](#preview-mode-vs-default-sms-app) · [Permissions](#permissions-and-why-theyre-needed) ·
[Privacy](#privacy) · [Build from source](#build-from-source) · [Known limitations](#known-limitations) ·
[Contributing](#contributing-and-security) · [License](#license)

## Features

**Organizing**
- Copies your existing SMS history. Copying only reads the phone's messages: nothing is changed or deleted, duplicates
  are skipped and the original timestamps are kept.
- Sorts messages into **Personal, Transactions, OTP, Promotions and Spam** using rules on the phone, including India's
  DLT sender suffixes (`-P`, `-S`, `-T`, `-G`). You can move any sender to another category, and the app remembers.
- Full-text search, dual SIM, blocking senders, and an optional app lock (fingerprint or screen lock).

**OTPs**
- One tap copies an OTP from the notification, the OTP tab or the message.
- Old OTPs can be archived automatically (hidden from your tabs, never deleted, restorable).

**Scam protection** (all checked on the phone, nothing looked up online)
- Red "Looks like a scam" or yellow "Be careful" warnings with the reasons in plain words, for common Indian scams:
  fake KYC or account block, power disconnection, e-challan and parcel links, app-file (APK) links, OTP and PIN
  tricks, prizes and job offers. Clear scams from ordinary mobile numbers are moved to Spam (never deleted).
- Tapping a link first shows the real website and any warning signs before anything opens.
- An OTP that arrives during a phone or WhatsApp call gets an "On a call? Don't share this OTP" warning.
- Optional: hide the app from screen-sharing apps (AnyDesk, TeamViewer), screen recordings and screenshots.

**Money**
- Monthly spending and income worked out from bank SMS, upcoming bills with due dates, and bill reminders.

**Backups**
- Backup files in the "SMS Backup & Restore" XML format, so either app can read them.
- Optional weekly automatic backups to a folder you choose, keeping only the last few files.
- Optional password protection (AES-256-GCM; the password itself is never stored).

**Look**
- Follows your phone's colours (Material You) and dark mode.
- Optional **glass look**: frosted-glass bars over a soft colour background on the home and chat screens. Message
  text, OTPs and scam warnings stay on solid backgrounds. Turn it on in **Settings › Look**.

**Picture and group messages (MMS)**
- Receives photos and group messages. Android's own MMS service downloads them; the app still has no internet access.

## Requirements

- An Android phone running **Android 12 or newer**.
- The app isn't on the Play Store. You install the APK file yourself ("sideloading"). The
  [user guide](USER-GUIDE.md#1-install-the-app) explains how, including what to do if Google Play Protect or Samsung
  Auto Blocker stops the install.
- To build it yourself: a Windows, macOS or Linux computer (see [Build from source](#build-from-source)).

## Quick start

1. **Back up your messages first** with another app, as a safety net
   ([how](USER-GUIDE.md#0-before-anything-make-an-independent-backup-5-minutes)).
2. **Get the APK.** If the [Releases page](https://github.com/anujmagazine/offline-sms-organizer/releases) lists an
   APK, download it. If it's empty, [build the APK yourself](#build-from-source).
3. **Install it** ([step by step](USER-GUIDE.md#1-install-the-app)). Installing over USB is the most reliable way.
4. **Open the app, allow the permissions it asks for, and tap "Copy my messages".** Your existing SMS are copied into
   the app. The phone's messages aren't changed ([details](USER-GUIDE.md#2-copy-your-existing-messages-and-check-them)).
5. **Try it in Preview mode** for a few days. Your current SMS app keeps sending and receiving messages, and this app
   shows and sorts them (see the next section).
6. **When you're happy, make it your default SMS app:** tap **Make default** and confirm in Android's dialog
   ([details and how to switch back](USER-GUIDE.md#4-switch-your-default-sms-app-when-youre-ready)).
7. **Optional:** set up weekly backups in **Settings › Backup & restore** ([details](USER-GUIDE.md#3-back-up-your-messages)).

## Preview mode vs default SMS app

Android lets only one app at a time, the **default SMS app**, send messages and write to the phone's SMS storage.
Until you make Offline SMS Organizer the default, it runs in **Preview mode**.

| | Preview mode | Default SMS app |
|---|---|---|
| Shows, sorts and searches all your messages | ✅ | ✅ |
| Notifications for new messages, with Copy OTP | ✅ (your other app notifies too; this can be turned off in Settings) | ✅ |
| Scam warnings and Money | ✅ | ✅ |
| Sending SMS, and Reply from a notification | ❌ | ✅ |
| Saves received messages to the phone's SMS storage | ❌ (your other app does) | ✅ |
| Downloads picture messages (MMS) | ❌ (shown once your other app has downloaded them) | ✅ |
| Deleting a message | Removes it from this app only | Removes it from this app **and** the phone |

The app never makes itself the default without asking. You always confirm in Android's own dialog, and you can switch
back at any time in **phone Settings › Apps › Choose default apps › SMS app**.

## Permissions and why they're needed

| Permission | Why |
|---|---|
| SMS (read, receive, send) | To copy, show, receive and send your messages |
| MMS and WAP push | To receive picture and group messages |
| Contacts | To show names instead of numbers. Contacts are only read, never changed. Names are written into backup files, as in SMS Backup & Restore |
| Phone | To tell your SIM cards apart on dual-SIM phones. The app never makes calls |
| Notifications | To show new messages and OTPs |
| Biometrics | For the optional app lock |
| Ignore battery optimization | Optional, so that phones like Samsung don't delay OTP notifications |

There's **no internet permission**. Android's settings screens don't list the internet permission at all, so you
can't confirm this from the phone itself. You can confirm it from the APK file instead: every automatic build checks
it, and you can run `aapt2 dump permissions app-release.apk` yourself (`aapt2` comes with the Android SDK build tools).

## Privacy

- **No internet access.** The app's manifest removes the INTERNET permission, so Android blocks all network
  access, even from a library. Every automatic build on GitHub checks that the APK still has no INTERNET permission.
- **No message text, OTPs or phone numbers in logs.**
- **No Android cloud backup or phone-to-phone transfer** (such as Samsung Smart Switch) of the app's data. Messages
  leave the phone only in backup files you create yourself, optionally password-protected.
- **Nothing is deleted without asking.** Copying from the phone only reads it. Scam handling only moves messages to
  Spam, and OTP cleanup only archives them.

## Build from source

You'll need:
- **JDK 17** (for example from [Adoptium](https://adoptium.net/)).
- The **Android SDK** with platform 36. The easiest way to get it is to install
  [Android Studio](https://developer.android.com/studio).
- An internet connection the first time you build, so Gradle can download its tools.

### Option A: Android Studio

1. **File › New › Project from Version Control**, paste `https://github.com/anujmagazine/offline-sms-organizer.git`
   and click **Clone**.
2. Wait for the Gradle sync to finish.
3. To build an APK: **Build › Generate App Bundles or APKs › Generate APKs**. To install it straight onto a phone
   connected by USB, pick the **app** configuration and click **Run**.

### Option B: command line

1. Get the code:
   ```
   git clone https://github.com/anujmagazine/offline-sms-organizer.git
   cd offline-sms-organizer
   ```
2. Tell Gradle where the Android SDK is. Either set the `ANDROID_HOME` environment variable, or create a file called
   `local.properties` in the project folder with one line:
   ```
   sdk.dir=C\:\\Users\\YOU\\AppData\\Local\\Android\\Sdk
   ```
   (Use your own path. On macOS it's usually `sdk.dir=/Users/YOU/Library/Android/sdk`; on Linux,
   `sdk.dir=/home/YOU/Android/Sdk`.)
3. Build. On **Windows** use `gradlew`; on **macOS and Linux** use `./gradlew`:

   | Command (Windows) | Command (macOS/Linux) | What you get |
   |---|---|---|
   | `gradlew assembleRelease` | `./gradlew assembleRelease` | The app to install: `app/build/outputs/apk/release/app-release.apk` |
   | `gradlew testDebugUnitTest` | `./gradlew testDebugUnitTest` | Runs the unit tests (report in `app/build/reports/tests/`) |
   | `gradlew assembleDebug` | `./gradlew assembleDebug` | A development build, `app-debug.apk`. It installs alongside the release app, as a separate app (`org.newsms.organizer.debug`) |

4. Install on a phone connected by USB, with USB debugging turned on
   ([how](USER-GUIDE.md#option-a-usb-cable-recommended)):
   ```
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

### Signing, and keeping your data when you update

Android installs an update over an existing app only if both are signed with the **same key**. Otherwise you have
to uninstall first, which erases the app's data (you'd restore it from a backup file).

- **Without any setup**, release builds are signed with your computer's Android debug key. That's fine for trying the
  app on your own phone, but keep building on the same computer, or updates won't install over it.
- **To use your own permanent key:**
  1. Create one (it asks for a password):
     ```
     keytool -genkeypair -v -keystore signing/my-release.jks -storetype PKCS12 -alias mykey -keyalg RSA -keysize 4096 -validity 36500
     ```
     (Create the `signing` folder first. `keytool` comes with the JDK.)
  2. Copy `keystore.properties.example` to `keystore.properties` and fill in the passwords.
  3. Build with `assembleRelease` as above.

  Both files are already listed in `.gitignore`, so they won't be committed. Back them up somewhere private: if
  they're lost, future builds can't update the installed app.
- An APK you build yourself **can't update** an APK downloaded from the Releases page, or the other way round,
  because they're signed with different keys. Pick one source and stay with it, or export a backup before switching.

## Project structure

All code is in `app/src/main/java/org/newsms/organizer/`; tests are in `app/src/test/`.

| Package | What's in it |
|---|---|
| `core` | Pure Kotlin with no Android code: sender addresses, OTP extraction, categorizer, scam checks, bank and bill SMS parser, MMS format reader, backup encryption |
| `data` | The app's SQLite database (with FTS4 search), sender rules, settings, backup key |
| `sms` | Reading and writing the phone's SMS and MMS storage, sync, sending and receiving |
| `backup` | XML backup import and export, weekly backup worker |
| `notify` | Notifications and their buttons (Copy OTP, Reply, Mark read), bill reminders, MMS retries |
| `ui` | Jetpack Compose screens |

Third-party libraries are AndroidX/Jetpack Compose and [Haze](https://github.com/chrisbanes/haze) (glass blur), all
under the Apache 2.0 licence, which is compatible with the GPL v3. None of them can reach the internet.

The phone's SMS storage (Android's Telephony provider) stays the master copy. The app's own database adds
categories, OTPs, search, your sender choices, and messages imported from backup files.

## Known limitations

- **Picture messages:** received, but sending pictures or replying to group messages isn't supported yet. Picture
  messages aren't included in backup files (they stay in the phone's storage).
- **Backups** don't yet include your app choices (moved or blocked senders, bills marked paid).
- **RCS** (Google's chat features) isn't available to third-party apps, so only SMS and MMS are supported.
- **Spending totals are approximate.** They depend on your bank sending an SMS in a format the app recognises.
- **Scam warnings are a helper, not a guarantee.** They look only at the message itself, with no online lookups, so
  they can miss a new kind of scam or occasionally warn about a genuine message.
- **No iPhone version.** iOS doesn't let apps read SMS.

## Contributing and security

Bug reports and pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). **Never paste real messages,
OTPs, phone numbers or backup files into issues.** Rewrite them with made-up details. To report a security problem
privately, see [SECURITY.md](SECURITY.md).

## License

Copyright (C) 2026 Anuj Magazine

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
version. It is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See [LICENSE](LICENSE) for the full text.
