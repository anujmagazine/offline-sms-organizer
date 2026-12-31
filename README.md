# Offline SMS Organizer

[![Build](https://github.com/anujmagazine/offline-sms-organizer/actions/workflows/build.yml/badge.svg)](https://github.com/anujmagazine/offline-sms-organizer/actions/workflows/build.yml)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

A private SMS app for Android that works fully offline. It was built to replace Microsoft SMS Organizer, which is
being retired. It sorts your messages, makes OTPs easy to copy, warns about scams, adds up your spending, and reminds you
of bills, trips and appointments. Everything stays on your phone: the app has **no internet permission**, no accounts, no
analytics and no ads.

It's tuned for India (DLT sender IDs, Indian bank SMS, Indian scam patterns), but works with any SMS.

**[Download the APK](https://github.com/anujmagazine/offline-sms-organizer/releases/latest)** (Android 12 or newer) · [How to install it](#install-it-step-by-step)

> **In India, a normal APK install may be blocked.** That's Google Play Protect, which blocks apps that can read SMS when
> they're installed from a browser, chat app or file manager. [Why, and what to do](#why-google-may-block-the-install).

> Not affiliated with or endorsed by Microsoft. "SMS Organizer" is mentioned only to describe what this app replaces.

**Contents:** [Why you can trust it](#why-you-can-trust-this-app) · [Install it](#install-it-step-by-step) ·
[If something blocks you](#if-something-blocks-you) · [Features](#features) ·
[Preview mode vs default SMS app](#preview-mode-vs-default-sms-app) · [Which phones](#which-phones-it-works-on) · [Permissions](#permissions-and-why-theyre-needed) ·
[Privacy](#privacy) · [Battery use](#battery-use) · [Build from source](#build-from-source) · [Known limitations](#known-limitations) ·
[Contributing](#contributing-and-security) · [License](#license)

| Your messages, sorted | Trips, appointments and bills | Scam warnings in plain words | Spending and bills |
|---|---|---|---|
| <img src="docs/images/home.png" width="200" alt="Home screen with an upcoming train, category tabs and a Copy OTP button"> | <img src="docs/images/upcoming.png" width="200" alt="Upcoming screen with a train, a flight, appointments and a cancelled bus"> | <img src="docs/images/scam-warning.png" width="200" alt="A message flagged as a likely scam, with the reasons"> | <img src="docs/images/money.png" width="200" alt="Monthly spending and an upcoming electricity bill"> |

<sub>All messages in these screenshots are made up.</sub>

## Why you can trust this app

An SMS app sees your OTPs and bank messages, so you should be careful. Here is what you can check, what has been
done, and what hasn't.

**What you can check yourself**
- **It can't send your messages over the internet.** The app doesn't have Android's internet permission, so Android
  blocks it from connecting to anything. Every build on GitHub is
  [checked for this automatically](.github/workflows/build.yml) and fails if the permission ever appears.
- **All the code is public**, under the GPL v3 licence, so anyone can read it or build the app themselves.
- **You don't have to switch to try it.** It starts in Preview mode, where your current SMS app keeps working and this
  app doesn't change anything in the phone's message storage.
- **It's light on the battery.** Nothing runs all the time: no constant checking, no location, no syncing, no ads. It wakes up for a
  new message, a reminder, a bill check once a day, and a weekly backup if you turn that on. In our test, receiving messages
  took **about 94% less processor time than Google Messages** ([how we measured](#battery-use)). To see it on your phone, open
  its **Settings › Battery** and look at the usage by app.

**What has been done** (as of version 0.11.2, 25 December 2026)

| | |
|---|---|
| **Time in development and testing** | 18 days, from the first working version on 8 December to 25 December 2026, over 18 versions |
| **Automated tests** | 157, run on every change. They include 20,000 deliberately damaged picture messages and oversized messages built to crash the app |
| **Bugs found and fixed** | More than 60, listed in the [changelog](CHANGELOG.md) |
| **Security reviews** | Three reviews of the source code (0.8.1, 0.9.2 and 0.11.2). The problems they found are fixed and listed in the changelog |
| **Tried on** | An Android 14 emulator, and the author's own Samsung phone, where it's the default SMS app |

**What you should know before relying on it**
- **It's new.** It has had days of testing, not months, and on one real phone. Keep a separate backup of your messages
  (step 1 below), and use Preview mode for a few days before you switch.
- **It was written with the help of an AI assistant (Claude)**, which also did the code reviews. No independent
  security professional has audited it. If you are one, [please look](SECURITY.md).
- Not yet confirmed on real phones: picture messages from Indian carriers, two real SIMs, and phones that aren't
  Samsung. The [user guide](USER-GUIDE.md#8-what-works-and-what-doesnt-version-0112) lists exactly what was tested and how.

## Install it, step by step

**For the USB steps you need:** an Android phone with **Android 12 or newer** (check in **Settings › About phone › Software information ›
Android version**), a computer, and a USB cable that can carry data. It takes about 20 minutes.

There are two ways to install the same APK:

| | Works in India? | What you need |
|---|---|---|
| **Over USB** (the steps below) | Yes, this is how the author installs it | A computer and a USB cable |
| **[Directly on the phone](#installing-without-a-computer)** | Often blocked by Play Protect | Only the phone |

### Why Google may block the install

Scammers in India spread fake apps that read people's OTPs. So Google Play Protect automatically blocks an app if both of
these are true:

- it's installed from a **web browser, messaging app or file manager**, and
- it asks for permissions that are often misused for fraud, such as **reading or receiving SMS**.

Every SMS app needs those permissions, so the block isn't a sign that something was found in this one. Installing over USB
avoids it.

**Google's own pages:** [the announcement for India](https://blog.google/intl/en-in/products/launching-enhanced-fraud-protection-pilot-in-india/) (October 2024)
and [the current guidance for developers](https://developers.google.com/android/play-protect/warning-dev-guidance), which describes
the block without limiting it to India.

**This app isn't on the Play Store**, so the only official download is this GitHub page.

> Menu names below are for Samsung. Other phones use slightly different names; if you can't find one, use the search box
> at the top of the phone's Settings.

### Step 1. Back up your messages (safety net)

1. On the phone, install **SMS Backup & Restore** (by SyncTech) from the Play Store.
2. Open it, tap **Set up a backup**, choose **Messages**, and save the backup **on your phone**.
3. Copy the backup file (it ends in `.xml`) to your computer. Keep it private: it contains your messages.

### Step 2. Download two things on the computer

1. **The app:** open the [latest release](https://github.com/anujmagazine/offline-sms-organizer/releases/latest) and, under
   **Assets**, download **`OfflineSmsOrganizer-0.11.2.apk`** (or the newest version shown). Only download it from this
   GitHub page.
2. **Google's USB tool (adb):** open
   [SDK Platform-Tools](https://developer.android.com/tools/releases/platform-tools), and download the one for
   Windows, Mac or Linux.
3. **Unzip** the Platform-Tools file (Windows: right-click › **Extract All**). You get a folder called
   **`platform-tools`**.
4. **Move the `.apk` file into the `platform-tools` folder.**

### Step 3. Get the phone ready

1. **Samsung only, turn off Auto Blocker:** **Settings › Security and privacy › Auto Blocker › Off**. While it's on, it
   blocks installs and USB commands. You'll turn it back on in step 7.
2. **Turn on Developer options:** **Settings › About phone › Software information**, then tap **Build number** 7 times.
   Enter your PIN if asked. You'll see "Developer mode has been turned on". (On many other phones, **Build number** is
   directly in **About phone**. On Xiaomi, tap **OS version** or **MIUI version** instead.)
3. **Turn on USB debugging:** go back to the main Settings page, scroll to the bottom, open **Developer options**, turn on
   **USB debugging**, and tap **OK**. On Xiaomi, Redmi and POCO phones, also turn on **Install via USB**.
4. **Connect the phone to the computer** with the USB cable and unlock the phone.
5. The phone asks **"Allow USB debugging?"** Tap **Allow**. If you don't see it, unplug the cable and plug it in again.

### Step 4. Install the app

1. **Open a command window in the `platform-tools` folder:**
   - **Windows:** open the folder in File Explorer, click the address bar at the top, type `cmd` and press **Enter**.
   - **Mac:** open **Terminal**, type `cd ` (with a space), drag the `platform-tools` folder onto the window, and press
     **Return**.
   - **Linux:** right-click inside the folder and choose **Open in Terminal**.
2. **Check that the computer sees the phone.** Type this and press Enter:

   | Windows | Mac and Linux |
   |---|---|
   | `adb devices` | `./adb devices` |

   You should see a line ending in **`device`**. If it says `unauthorized` or nothing is listed, see
   [If something blocks you](#if-something-blocks-you).
3. **Install.** Use the exact name of the file you downloaded:

   | Windows | Mac and Linux |
   |---|---|
   | `adb install -r OfflineSmsOrganizer-0.11.2.apk` | `./adb install -r OfflineSmsOrganizer-0.11.2.apk` |

   It's done when you see **`Success`**. If the phone shows a message about the app during the install, choose to install it.

### Step 5. Open the app and copy your messages

1. On the phone, open **Offline SMS Organizer** from the app list and tap **Get started**.
2. Tap **Allow**. Android then asks about SMS, contacts, phone and notifications, one at a time. Tap **Allow** for each
   ([why each is needed](#permissions-and-why-theyre-needed)).
3. Tap **Copy my messages** and wait for the summary. **Errors** should be 0. This only reads the phone's messages.
4. Tap **Open my messages**.
5. **Check that nothing is missing:** tap the **gear icon** (Settings) and look under **Messages on this phone** for
   **"✓ Every SMS on the phone is in the app."**

### Step 6. Try it, then switch when you're ready

1. **Use it in Preview mode for a few days.** Your current SMS app still sends and receives. Both apps may notify you.
2. **To switch:** in the app, open **Settings** (gear icon) and tap **Make Offline SMS Organizer the default**, then
   choose **Offline SMS Organizer** in Android's own window and confirm.
3. **So OTP alerts aren't delayed:** in the app's **Settings › Notifications & reliability**, tap **Allow running in
   background** and confirm. On Samsung, also open the phone's **Settings › Battery › Background usage limits › Never
   sleeping apps** and add **Offline SMS Organizer**.
4. **Test it:** ask someone to send you an SMS, and reply to it.
5. **Set up backups:** in the app's **Settings › Backup & restore**, turn on **Password-protect backups** (write the
   password down; it can't be reset), then **Weekly automatic backup**.

**To go back to your old app at any time:** phone **Settings › Apps › Choose default apps › SMS app**. Your messages stay
on the phone either way.

### Step 7. Turn your phone's protections back on

1. **Settings › Developer options › USB debugging: Off.**
2. **Samsung: Settings › Security and privacy › Auto Blocker: On.**
3. If you turned off Play Protect scanning, turn it back on.

The app keeps working with all of these back on.

### Updating later

Download the new `.apk` from the [releases page](https://github.com/anujmagazine/offline-sms-organizer/releases) and repeat
steps 3, 4 and 7. **Don't uninstall the old version first**, because that erases the app's data. The app has no internet
access, so it can't tell you about updates. To hear about them, click **Watch › Custom › Releases** on this GitHub page.

### Installing without a computer

This works on some phones. In India it's often blocked by Google Play Protect ([why](#why-google-may-block-the-install)).

1. In the phone's browser, open the
   [latest release](https://github.com/anujmagazine/offline-sms-organizer/releases/latest) and download the `.apk` file.
2. On Samsung, turn off **Settings › Security and privacy › Auto Blocker**.
3. Tap the downloaded file. If Android asks, allow your browser to **install unknown apps**, go back, and tap **Install**.
4. If Android won't let you allow SMS access, or shows **"Restricted setting"**, follow
   [this fix](#if-something-blocks-you).
5. Continue from [step 5](#step-5-open-the-app-and-copy-your-messages), then turn Auto Blocker back on and remove the
   browser's permission to install unknown apps.

### If something blocks you

| What you see | What to do |
|---|---|
| **USB debugging is greyed out** | Turn off **Auto Blocker** (step 3.1). If it's still grey, turn Developer options off and on again and restart the phone. |
| `adb` **is not recognized / command not found** | The command window isn't in the `platform-tools` folder. Repeat step 4.1. In Windows PowerShell, type `.\adb` instead of `adb`. |
| **`adb devices` shows nothing** | Try another cable (some only charge) and another USB port. On the phone, pull down the notifications, tap the USB notification and choose **Transferring files**. On Windows, install your phone maker's USB driver (Samsung: "Samsung Android USB Driver") and restart. |
| **`unauthorized`** | Unlock the phone and tap **Allow** on "Allow USB debugging?". If it doesn't appear, unplug and reconnect. |
| **`INSTALL_FAILED_USER_RESTRICTED`** (Xiaomi, Redmi, POCO) | Turn on **Developer options › Install via USB**, and accept the message on the phone. |
| **`INSTALL_FAILED_UPDATE_INCOMPATIBLE`** | A copy from another source is installed (for example one you built). Export a backup in that app, uninstall it, install this one, and import the backup. |
| **"App blocked to protect your device"** (Play Protect) | Use the USB steps above. If you can't, open **Play Store › your profile picture › Play Protect › ⚙**, turn off **Scan apps with Play Protect**, install, and **turn it back on straight away**. While it's off your phone isn't checked for harmful apps. |
| **"Restricted setting"**, or SMS access is greyed out | Phone **Settings › Apps › Offline SMS Organizer › ⋮** (top right) **› Allow restricted settings**. Then open the app and tap **Allow** again. The ⋮ option appears only after Android has blocked the permission once. |
| **"App not installed"** | Check free space. If another copy is installed, see `INSTALL_FAILED_UPDATE_INCOMPATIBLE` above. |

Still stuck? [Open an issue](https://github.com/anujmagazine/offline-sms-organizer/issues/new/choose) with your phone
model, Android version and the exact error text. Never include real messages or numbers.

**Coming in 2027:** Google plans to extend its [developer verification](https://developer.android.com/developer-verification)
rules worldwide. After that, phones may refuse apps from developers who haven't registered with Google, or make you go
through extra steps. Google says installing over USB with adb, as above, will keep working.

### Check that your download is genuine (optional)

Each release lists the SHA-256 checksum of its APK. To compare, run `certutil -hashfile OfflineSmsOrganizer-0.11.2.apk SHA256`
on Windows, or `shasum -a 256 OfflineSmsOrganizer-0.11.2.apk` on Mac and Linux. Official releases are always signed with the
certificate whose SHA-256 fingerprint is:

```
3d5573c47f61e4409290101f29591f8c2307dba4bf0db84c52aaaa8148983f11
```

(To see it, run `apksigner verify --print-certs` on the APK. `apksigner` comes with the Android SDK build tools.)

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
  tricks, prizes and job offers. Clear scams from numbers that aren't in your contacts are moved to Spam (never deleted).
- Tapping a link first shows the real website and any warning signs before anything opens, even if the link is written to
  look like your bank's.
- App files (APK) sent as attachments can't be opened, even when they're disguised with another name.
- An OTP that arrives during a phone or WhatsApp call gets an "On a call? Don't share this OTP" warning.
- Optional: hide the app from screen-sharing apps (AnyDesk, TeamViewer), screen recordings and screenshots.

**Upcoming**
- Trains, flights, buses and appointments from your SMS in one list by date, together with bills to pay. Tap the calendar
  icon to open it. Trips and appointments for today or tomorrow, and bills due within 3 days, also show on the home screen.
- Reminders around 7 pm the evening before and about 3 hours before. Later SMS about a cancellation or new time update
  the entry, and if a change isn't clear, the app asks you to check the message.
- You can change the date or time of an entry, or remove it.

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

**A hidden surprise** 🎉
- There's a small year-end treat hidden in Settings. If you know how to unlock Android's own secret, you know how to find it.
  (Stuck? The [user guide](USER-GUIDE.md#a-hidden-surprise) has a spoiler.)

**Picture and group messages (MMS)**
- Receives photos and group messages. Android's own MMS service downloads them; the app still has no internet access.

## Preview mode vs default SMS app

Android lets only one app at a time, the **default SMS app**, send messages and write to the phone's SMS storage.
Until you make Offline SMS Organizer the default, it runs in **Preview mode**.

| | Preview mode | Default SMS app |
|---|---|---|
| Shows, sorts and searches all your messages | ✅ | ✅ |
| Notifications for new messages, with Copy OTP | ✅ (your other app notifies too; this can be turned off in Settings) | ✅ |
| Scam warnings, Upcoming and Money | ✅ | ✅ |
| Sending SMS, and Reply from a notification | ❌ | ✅ |
| Saves received messages to the phone's SMS storage | ❌ (your other app does) | ✅ |
| Downloads picture messages (MMS) | ❌ (shown once your other app has downloaded them) | ✅ |
| Deleting a message | Removes it from this app only | Removes it from this app **and** the phone |

The app never makes itself the default without asking. You always confirm in Android's own dialog, and you can switch
back at any time in **phone Settings › Apps › Choose default apps › SMS app**.

## Which phones it works on

It should run on any phone with **Android 12 or newer**, but few phones have been tried so far.

| Phone | Status | What to know |
|---|---|---|
| Samsung | Used every day by the author | Add the app to **Never sleeping apps**, or OTP notifications can be late |
| Google Pixel and similar | Tested on an Android 14 emulator only | Nothing extra expected |
| Xiaomi, Redmi, POCO, OPPO, realme, OnePlus, vivo, Huawei, HONOR | **Not tested yet** | These may stop apps in the background, which delays messages |

For these brands, the app shows what to change in **Settings › Notifications & reliability**. The menu names come from public
guides and can differ on your phone. If something doesn't work, or works well, please
[tell us](https://github.com/anujmagazine/offline-sms-organizer/issues/new/choose) your phone model and Android version.

**OTPs in Preview mode:** newer Android versions can hold back some OTP messages for up to 3 hours from apps that aren't the
default SMS app. If an OTP doesn't show up here, look in your other SMS app. As the default app, this one gets them straight away.

## Permissions and why they're needed

| Permission | Why |
|---|---|
| SMS (read, receive, send) | To copy, show, receive and send your messages |
| MMS and WAP push | To receive picture and group messages |
| Contacts | To show names instead of numbers. Contacts are only read, never changed. Names are written into backup files, as in SMS Backup & Restore |
| Phone | To tell your SIM cards apart on dual-SIM phones. The app never makes calls |
| Notifications | To show new messages and OTPs |
| Biometrics | For the optional app lock |
| Vibrate | For notifications |
| Run at startup | To set trip and appointment reminders again after a restart |
| Ignore battery optimization | Optional, so that your phone doesn't delay OTP notifications |

Some small permissions come from Google's libraries for scheduled work and fingerprint unlock: keep the
phone awake briefly, foreground service, and view network state. "View network state" only tells an app *whether* the
phone is connected. It doesn't let it connect to anything.

There's **no internet permission**. Android's settings screens don't list the internet permission at all, so you
can't confirm this from the phone itself. You can confirm it from the APK file instead: every automatic build checks
it, and you can run `aapt2 dump permissions app-release.apk` yourself (`aapt2` comes with the Android SDK build tools).

## Privacy

- **No internet access.** The app's manifest removes the INTERNET permission, so Android blocks all network
  access, even from a library. Every automatic build on GitHub checks that the APK still has no INTERNET permission.
- **No message text, OTPs or phone numbers in logs.**
- **No Android cloud backup or phone-to-phone transfer** (such as Samsung Smart Switch) of the app's data. Messages
  leave the phone only in backup files you create yourself, optionally password-protected, or when you send or share
  something yourself.
- **The picture you can share from the hidden surprise** has only counts, a date and a fun title: no names, phone numbers,
  amounts or message text. Nothing is shared until you tap the button and choose where to send it.
- **Nothing is deleted without asking.** Copying from the phone only reads it. Scam handling only moves messages to
  Spam, and OTP cleanup only archives them.

## Battery use

**What was measured (24 December 2026):** the processor time each app used to receive the same kind of 16 made-up SMS with the
screen off, on an Android 14 emulator holding about 4,000 messages. Each app was the default SMS app for its own runs, and
each was measured three times.

| | Run 1 | Run 2 | Run 3 | Average |
|---|---|---|---|---|
| Offline SMS Organizer 0.11.1 | 0.50 s | 0.32 s | 0.31 s | **0.38 s** |
| Google Messages (May 2023 version, not signed in) | 7.50 s | 6.48 s | 6.14 s | **6.71 s** |

With the screen off and no messages arriving, this app used 0.01 s of processor time in 40 seconds.

**What this doesn't tell you**
- Processor time is only one part of battery use. **It doesn't mean your battery lasts 94% longer.** On most phones the screen
  and the mobile network use far more than any SMS app does.
- Google Messages does more, such as RCS chat, and newer versions may behave differently.
- It hasn't been compared with Microsoft SMS Organizer or other SMS apps, or measured on a real phone yet.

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
   ([how](#step-3-get-the-phone-ready)):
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
| `core` | Pure Kotlin with no Android code: sender addresses, OTP extraction, categorizer, scam checks, bank and bill SMS parser, trip and appointment parser, yearly summary, MMS format reader, backup encryption |
| `data` | The app's SQLite database (with FTS4 search), sender rules, settings, backup key |
| `sms` | Reading and writing the phone's SMS and MMS storage, sync, sending and receiving |
| `backup` | XML backup import and export, weekly backup worker |
| `notify` | Notifications and their buttons (Copy OTP, Reply, Mark read), bill, trip and appointment reminders, MMS retries |
| `ui` | Jetpack Compose screens |

Third-party libraries are AndroidX/Jetpack Compose and [Haze](https://github.com/chrisbanes/haze) (glass blur), all
under the Apache 2.0 licence, which is compatible with the GPL v3. None of them can reach the internet.

The phone's SMS storage (Android's Telephony provider) stays the master copy. The app's own database adds
categories, OTPs, search, your sender choices, and messages imported from backup files.

## Known limitations

- **Picture messages:** received, but sending pictures or replying to group messages isn't supported yet. Picture
  messages aren't included in backup files (they stay in the phone's storage).
- **Backups** don't yet include your app choices (moved or blocked senders, bills marked paid, changes to Upcoming).
- **Upcoming reads only what the SMS says.** It can miss a message or get one wrong, and it can't know about live delays.
  It has been tested with made-up messages, not yet with many real ones. Always check your ticket.
- **Tested on few phones,** and some OTPs can be late in Preview mode. See [Which phones it works on](#which-phones-it-works-on).
- **Built for India.** Scam warnings, bills and spending follow Indian senders and wording. Two numbers with the same last
  10 digits (for example one from another country) share a conversation.
- **RCS** (Google's chat features) isn't available to third-party apps, so only SMS and MMS are supported.
- **The hidden yearly summary** counts only messages still in the app, so deleted ones are missing.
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
