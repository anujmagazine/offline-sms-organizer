# Offline SMS Organizer: User Guide

A private SMS app for Android. It keeps all your messages on your phone, has no internet access,
sorts messages into **Personal, Transactions, OTP, Promotions and Spam**, warns about scams, and lists your
upcoming trips, appointments and bills.

Not installed yet? Start with [Install it, step by step](README.md#install-it-step-by-step).

---

## 0. Before anything: make an independent backup (5 minutes)

Do this first, whatever else you do.

1. Install **SMS Backup & Restore** (by SyncTech) from the Play Store.
2. Back up **SMS** to the phone's storage. Turn off its cloud upload if you want to stay fully offline.
3. Copy the `.xml` file to your PC.

Offline SMS Organizer only reads your messages during migration, so this is just a safety net.

---

## 1. Install the app

Follow **[Install it, step by step](README.md#install-it-step-by-step)** in the README. It covers every setting to change on
the phone, and what to do [if something blocks you](README.md#if-something-blocks-you).

---

## 2. Copy your existing messages (and check them)

1. Open **Offline SMS Organizer**, tap **Get started**, then tap **Allow** for the permissions.
2. Tap **Copy my messages**. You'll see a progress bar, then a summary:
   - **Added**: messages copied into the app
   - **Already in the app**: duplicates, which are skipped
   - **Errors**: should be 0
3. Check the result: **Settings (gear icon) › Messages on this phone**. It compares the number of messages on the phone
   with the number in the app and shows **✓ Every SMS on the phone is in the app** when none is missing.
4. Browse the tabs and search for a few old messages you know exist.

**Your messages in Microsoft SMS Organizer:** Microsoft's app keeps the actual messages in Android's shared SMS
storage, so they are all copied. What **can't** be copied is Microsoft's own extra data: its categories
(they're recalculated here), reminders, starred messages, its blocked list, and its Google Drive backups
(those use Microsoft's private format).

**Importing a backup file** (for example the XML from step 0, or from another phone):
**Settings › Backup & restore › Import a backup file**. Messages already in the app are skipped, so it's safe to import
the same file more than once.

---

## 3. Back up your messages

- **Settings › Backup & restore › Export backup now** saves one backup file. Choose where, for example Google Drive.
- **Weekly automatic backup**: turn it on and pick a folder on the phone. The app saves a new file there every week.
  **Keep in the folder** (Last 2 / 4 / 8 / All) deletes older backups made by this app after each new one.
  Other files in that folder are never touched.
- **Password-protect backups** (recommended if backups go to Google Drive or a PC): backups are encrypted and
  compressed, so nobody can read your OTPs and bank messages without the password. **Write the password down.
  If you forget it, protected backups can't be opened; there is no reset.** Protected files end in `.osmsbackup`
  and only this app can restore them.
- Without protection, backups are plain XML in the "SMS Backup & Restore" format, which most SMS apps can restore,
  and anyone with the file can read.
- The app never uploads anything. To get weekly backups into Google Drive without lifting a finger, point a
  folder-sync app (for example Autosync or FolderSync, set to **upload only**) at your weekly backup folder.
- **Restoring** (new phone or after a reset): install the app, then **Import a backup file** and pick it. For a
  protected backup you'll be asked for its password. On the same phone it opens without asking.
- **Phone-to-phone copy (Smart Switch) doesn't carry this app's messages or settings**, and neither does Google's
  backup. That's on purpose, so your messages never leave the phone that way. Move to a new phone with the app's own
  backup file as above.
- Picture messages and your app choices (moved or blocked senders, bills marked paid, changes to Upcoming) aren't in
  backups yet.

---

## 4. Switch your default SMS app (when you're ready)

Until you switch, the app is in **Preview mode**: it shows and organizes everything and notifies you of new messages,
but your current app still sends and receives them (and notifies too). The README has a
[table of what works in each mode](README.md#preview-mode-vs-default-sms-app).

**Suggested:** use Preview mode for a few days first, and check that new messages show up and the categories look right.

To switch:
1. Tap **Make default** (on the home screen or in Settings) and confirm in Android's dialog.
2. Allow notifications, and in **Settings › Notifications & reliability** tap **Allow running in background**.
3. On other brands (Xiaomi, OPPO, realme, OnePlus, vivo, Huawei, HONOR), the app's **Settings** shows what else to change.
   Samsung only: **Settings › Battery › Background usage limits › Never sleeping apps** › add Offline SMS Organizer.
   This stops Samsung from delaying OTP notifications.
4. Send yourself a test SMS from another phone and check the notification and the **Copy OTP** button.

**To switch back:** **phone Settings › Apps › Choose default apps › SMS app** › pick your previous app.
Messages received or sent with Offline SMS Organizer are stored in Android's shared SMS storage, so your previous app sees them.

---

## 5. Everyday use

- **Tabs:** All, Personal, Transactions, OTP, Promotions, Spam. The numbers show unread messages.
- **OTP:** tap **Copy OTP 123456** in the notification, in the OTP tab, or under the message.
- **Wrong category?** Open the conversation › **⋮** › **Move to category…**. All of that sender's messages, now and in future,
  go there. OTPs always stay in the OTP tab.
- **Block a sender:** **⋮ › Block sender**. Their messages go to Spam with no notification.
- **Delete:** long-press a message, or **⋮ › Delete conversation**. The app always asks first.
- **Dual SIM:** choose the SIM above the message box. Your choice is remembered.
- **App lock:** Settings › Privacy › App lock (fingerprint or screen lock).
- **Glass look:** Settings › Look › Glass look. Frosted-glass bars over a soft colour background on the home and
  chat screens; messages, OTPs and scam warnings stay on solid backgrounds. Uses a little more battery. Off by default.
- **Hide from screen sharing:** Settings › Privacy › Hide from screen sharing. The app then shows as a black screen
  to screen-sharing apps (AnyDesk, TeamViewer and similar), screen recordings and screenshots, and in the recent-apps
  preview. Scammers often ask you to "share your screen so I can help" and then watch your OTPs; with this on they
  see nothing. While it's on you can't take screenshots of the app either. Off by default.
- **Archive old OTPs:** Settings › Privacy › Archive old OTPs. Choose 1, 3, 7 or 30 days; the app shows how many
  will be archived and asks first. Archived OTPs leave your tabs, unread counts and search, but **nothing is deleted**:
  they stay in the phone's SMS storage and in backups. **Archived OTPs** lists them, with **Restore** and **Restore all**.
  A restored OTP is never archived again automatically.

### Scam warnings
The app checks every incoming SMS for common Indian scam patterns, on the phone (nothing is looked up online).
- **"Looks like a scam"** (red) or **"Be careful"** (yellow) appears above a risky message and in the list, with the
  reasons in plain words, for example "A bank wouldn't message you from an ordinary mobile number".
- **Clear scams** from numbers that aren't in your contacts go to the **Spam** tab without a notification. They are moved, never
  deleted. If one is genuine, open it › **⋮ › Move to category…**.
- **Picture messages with an app file (APK)** show "App file (APK) · blocked for your safety" and can't be opened
  from the app.
- **Links** are underlined, and risky ones are red. Tapping a link never opens it straight away: you first see the real
  website name and any warning signs (short links, app files, lookalike bank sites, look-alike
  letters from other alphabets, and links like `sbi.co.in@other-site.com` that hide the real website after an @). Risky links default to **Don't open**.
- **Who sent it:** the conversation header says **Registered sender · Transactional / Service / Promotional / Government**
  for businesses registered in India, or **Number from outside India**.
- **OTP notifications** say "Never share this code". If an OTP arrives **while you're on a call** (a phone call or a
  WhatsApp-style internet call), the notification instead says **"On a call? Don't share this OTP"** and "If the caller
  asked for this code, hang up. It's a scam." The code is still there when you expand the notification. The app only checks whether a call
  is going on; it can't see who you're talking to and needs no extra permission.
- It's a helper, not a guarantee: it can miss a new kind of scam or warn about a genuine message.
  If you've lost money, call **1930** (national cyber-crime helpline) straight away.

### Upcoming: trips, appointments and bills
Tap the **calendar icon** at the top of the home screen.
- **What's listed:** trains, flights, buses and appointments from business SMS, and your bills to pay, by date.
  SMS from ordinary mobile numbers aren't used, and neither are messages without a clear date.
- **Tap an entry** to open its message. Always check your ticket: the app can miss or misread an SMS, and it can't know
  about live delays.
- **Changes:** if a later SMS cancels the booking or gives a new time, the entry is updated. If it isn't clear what changed,
  you'll see "A later SMS mentions a change", and you should open the message.
- **Wrong date or time?** Tap **⋮ › Change date or time**. **⋮ › Remove from Upcoming** takes it off the list; the message stays.
- **Reminders:** around 7 pm the evening before, and about 3 hours before (not between 10 pm and 6 am). If the SMS has no
  time, around 8 am on the day. Android can deliver them up to an hour late when the phone is asleep. Turn them off in
  Settings › Upcoming.

### A hidden surprise
Somewhere in Settings there's **"Your year in SMS"**: a set of cards to swipe through, all worked out on the phone.
- **What it shows:** messages received, OTPs, likely scams, your busiest day, your most persistent advertiser, and how much
  came from actual people. In January it opens on the year that just ended. Use ‹ › to see other years.
- **Sharing:** the last card is a picture with only counts, a date and a fun title. It has no names, phone numbers, amounts or
  message text. Nothing is shared until you tap **Share this picture** and choose where to send it.
- **Good to know:** archived OTPs are counted, but messages you deleted aren't. The scam count is the app's best guess. It needs
  at least 20 messages from that year.

<details><summary>Show me where (spoiler)</summary>Settings › About: tap the version number 7 times.</details>

### Battery
The app does nothing until a message, a reminder, the daily bill check or a weekly backup needs it. To use even less, keep **Glass look**
off, and turn off reminders you don't need in Settings › Upcoming and Settings › Money. **Allow running in background** only
lets OTP alerts arrive on time; it doesn't keep the app running.

### Money: spending and bills
Tap **₹** at the top of the home screen. Totals are kept on this screen only, never on the home screen. The home screen just
shows a card for bills due in the next 3 days, and trips or appointments today or tomorrow.
- **Spent and received this month**, worked out from bank and card SMS in your Transactions tab. Use ‹ › to see other months.
- **Bills to pay:** credit card statements, electricity, mobile, broadband and similar bills with a due date.
  Tap **Mark paid** when you've paid. Bills disappear by themselves when the biller sends a "payment received" SMS.
- **Where it went** (top places) and **By account** (card or account ending).
- **A wrong entry?** Tap it › **Not a transaction**, and it's left out of the totals.
- **Reminders:** around 9 am when a bill is 3 days or less away, and again on the due day.
  Turn them off in Settings › Money.
- It's approximate: some payments send no SMS. When one payment sends two SMS, they're counted once.
  Paying your credit card bill isn't counted as spending, because the card purchases already are.
  Everything is worked out on the phone; nothing is sent anywhere.

---

## 6. Updating the app later

Install the new APK the same way. Your messages and settings stay, **as long as** the new version is signed with the
same key as the one already installed. Android refuses an update signed with a different key; the only way round it is
uninstalling, which erases the app's data (you'd then restore from your backup file).

**If you build the app yourself:** your signing key is the `.jks` file and `keystore.properties` you created (see the
README). Back both up somewhere private, such as a pen drive, and never commit, share or publish them.

---

## 7. Troubleshooting

| Problem | Fix |
|---|---|
| "App not installed" | Uninstall any older copy signed with a different key, or check that you have free space. |
| Install blocked by Samsung | Turn off **Auto Blocker** (Settings › Security and privacy), then turn it back on after installing. |
| "App blocked to protect your device" (Play Protect) | [Install over USB](README.md#install-it-step-by-step). |
| Can't allow SMS permission ("Restricted setting") | App info › ⋮ › **Allow restricted settings**, then allow again. |
| "… phone messages aren't in the app" | Settings › Messages on this phone › **Re-scan phone**. If the number stays the same, they're exact duplicates or messages you deleted in this app. |
| OTP notifications arrive late | Turn off battery optimization (Settings › Notifications & reliability) and add the app to **Never sleeping apps**. |
| No notifications in Preview mode | Check **Settings › Notifications & reliability › Notify even when not the default SMS app** is on, and that notifications are allowed for the app. |
| Two notifications for each message | In Preview mode your current SMS app notifies too. Turn off one of them, for example **Notify even when not the default SMS app** in this app's Settings. |
| A picture or group message doesn't arrive | Picture messages need **mobile data switched on** (they don't come over Wi-Fi). The app retries a few times; if it still fails you'll get a "Couldn't download a picture message" alert. Turn mobile data on and ask them to send it again. |
| A trip or appointment isn't in Upcoming | It needs a business SMS with a clear date. Ones from ordinary mobile numbers aren't used. If a business SMS was missed, [tell us](https://github.com/anujmagazine/offline-sms-organizer/issues/new/choose) with made-up details. |
| No reminder for a trip | Check **Settings › Upcoming**, and that notifications are allowed for the app. Reminders can be up to an hour late when the phone is asleep. |
| Can't reply to a bank/brand sender | Those senders (like VM-HDFCBK) can't receive SMS. That's normal. |

---

## 8. What works and what doesn't (version 0.11.2)

**Covered by automated tests:**
- Copying messages, skipping duplicates, keeping exact timestamps, skipping messages you deleted
- XML backup import and export (round-trip is exact: special characters, emoji, line breaks), damaged-file handling, and 20,000 messages in about 5 seconds
- Categorization and OTP detection on realistic Indian SMS examples
- Search, unread counts, sender categories and blocking

**Tested on an Android 14 emulator (simulated mobile network):** onboarding and permissions, copying existing SMS
(7 of 7, 0 errors), categories, switching the default app through Android's official dialog, receiving a live OTP
with the "Copy 482913" notification button, saving received messages to the phone's SMS storage, sending a reply
(confirmed sent), the phone-vs-app count check (9 = 9, no duplicates), exporting a backup through the file picker,
and installing an update without losing data or the default-app setting. No crashes.

**Still to confirm on a real phone:** real carrier SMS, dual SIM with two real SIMs, the notification Reply button,
Samsung battery behaviour, contact names, and Indian sender IDs with dashes (like "VM-HDFCBK-S").
The emulator removes the dashes, but the automated tests cover them.

**Money screen (0.3.0):** reading amounts, accounts, merchants and due dates is covered by automated tests on
common Indian bank, card and biller SMS formats. On the emulator, spending totals, bills, Mark paid and the 9 am
reminder all worked. Bank SMS formats vary, so tell us about any that are missed or wrong.

**Archive old OTPs (0.4.0):** automated tests check that only OTPs older than the limit are archived, that
they're hidden from tabs, counts and search but still stored and still exported, and that restored OTPs stay restored.
On the emulator: the confirmation count, archiving, the phone's SMS storage keeping the message, and Restore all worked.

**Picture and group messages (MMS), receiving only (0.5.0):** picture and group messages already on your phone
are copied in and shown with their photos. Once this is your default SMS app, new ones are downloaded
automatically, saved into the phone's own message storage, and notified. Tap a photo to open it full screen;
videos, audio and contact cards open in another app. The app still has **no internet permission**: Android's own MMS
service downloads them over your carrier's MMS connection.
Tested: the MMS format reader has automated tests (including thousands of damaged inputs that must fail safely).
On the emulator, with a fake carrier server on the PC, the full chain worked: carrier notice → Android download →
saved in the phone's storage → "received" reply to the carrier → notification "📷 Photo · …" → group conversation
with photo and sender names → tap opens the photo. One part was simulated: the emulator can't send the carrier's
notice over its radio, so a debug-only build handed it straight to the app (the release app doesn't contain this).
**Still to confirm on a real phone with an Indian carrier (Jio/Airtel/Vi):** a real picture message arriving.
Not yet: sending or replying with pictures, or replying to group messages. Picture messages aren't included in XML
backups (they stay in the phone's storage).

**Password-protected backups and "keep the last N" (0.6.0):** encryption is AES-256-GCM with a key made from
your password (PBKDF2, 310,000 rounds); the password itself is never stored. Weekly backups use a copy of the key
locked in the phone's secure hardware. Automated tests cover wrong passwords and tampered, cut-off or reordered
files. On the emulator: setting the password, a protected weekly backup (no readable text in the file), an
independent script on the PC decrypting it with the password and rejecting a wrong one, restoring on the same phone
without a password, restoring "as a new phone" with the password, a clear message for a wrong password, and
"Last 2" removing only older backups while leaving other files in the folder alone.

**Scam warnings (0.7.0):** 25 automated tests use made-up messages modelled on common Indian scams (KYC/account
block, power disconnection, e-challan app files, OTP-by-mistake, PIN-to-receive, lookalike bank sites, parcel links,
reward points, job offers, foreign lottery) and on genuine bank, OTP, bill, promo and friend messages that must not be
flagged. On the emulator: scams moved to Spam with their warning, a friend's link not flagged, the link check before
opening, and "Never share this code" on an OTP notification. Still to see on real phones: how often real messages
are flagged. Please report a wrong warning or a missed scam as a GitHub issue (rewrite the message with names,
numbers, codes and account details removed) so the rules can be tuned.

**Call and screen-sharing protection (0.8.0):** 4 automated tests check the OTP notification wording with and without a
call. On the emulator: an OTP that arrived during a phone call showed the "On a call? Don't share this OTP" warning in
place of the code, and an OTP after the call ended showed normally, and with "Hide from screen sharing" on, Android refused to capture the app's screen (it stayed on after
restarting the app, and capturing worked again once switched off). Still to see on a
real phone: the warning during a real phone call and a WhatsApp call, and the black screen in a real screen-sharing app.

Note: for the "Phone" permission, Android says "make and manage phone calls". The app uses it only to tell your SIM cards
apart. It never makes calls.

**Not supported yet / limited by Android:**
- **Sending MMS** (pictures, group replies): not yet. Receiving works (see above).
- **RCS chat** (Google Messages' "chat" mode): Android gives other apps no access to it.
- Microsoft's server features: live train/flight status, cloud spam lists, names for unknown numbers.
- Importing backup files adds messages to this app only. It doesn't write them back into the phone's SMS storage.

**Other phones (0.11.2):** on the Android 14 emulator, the update from 0.11.1 kept all messages, and `sms:` links, going back to
the list, Preview mode, backup export, a small screen with the largest text, dark mode and a wide screen all worked without
crashes. Other phone brands, other Android versions, phones without the usual settings screens, and the hidden Recents preview
have not been tried on real devices. If something is wrong on your phone, please report it.

**Battery (0.11.1):** background work was reviewed and measured on the emulator ([results](README.md#battery-use)). Afterwards,
receiving in both modes, a new message right after a forced stop, and picking up a missed message on opening all still worked. **Still to
confirm:** battery use on a real phone.

**Your year in SMS (0.11.0):** automated tests check the counts and that no sender reaches the shared picture. On the
emulator, the totals matched a made-up year of 3,678 messages, and the picture opened in Android's share window.

**Upcoming (0.10.0):** 16 automated tests cover made-up train, flight, bus and appointment SMS, wording that must not
create an entry, changes and cancellations, and reminder times. On the emulator: updating from an older version kept all messages,
the 7 pm reminder appeared with the app closed, a "rescheduled" SMS moved the train and its reminder, reminders were set
again after a restart, and changing, removing and undoing worked. **Still to confirm:** real SMS from railways, airlines, bus
companies and clinics, whose wording varies, and reminders on a real phone. If one is missed or wrong, tell us with
made-up details.

**Glass look (0.9.0):** checked on the emulator in light and dark mode: frosted top bar and tabs on the home screen
with conversations blurred underneath, frosted top bar and message box in a chat, solid message cards and bubbles,
and switching it on and off in Settings without restarting. Still to see on real phones: smoothness while scrolling
on older or cheaper phones.

**Second review (0.9.2):** the whole code was read again before announcing the app, and 16 bugs were fixed (see the
[changelog](CHANGELOG.md)). On the emulator: the missed-message bug was reproduced in 0.9.1 and gone in 0.9.2, deleting a
conversation removed only its own message from the phone, the app lock appeared after a theme change in the background,
an update from 0.9.1 kept all data, and a clean install copied 21 of 21 messages with 0 errors. The Android 12 and 13
fix is checked by the build tools; it hasn't been run on a phone with those versions.

**Security review (0.8.1):** before open-sourcing, the whole source was reviewed for security problems. Fixed: a long
specially-made SMS (like "a.a.a.a…") could crash the app through the link checker; Smart Switch could copy the app's
messages and backup settings to another phone; retrying a failed message when the app wasn't the default deleted it;
an unexpected error in background work could crash the app; picture-message attachments that are app files (APK)
could be opened; backup files with a DOCTYPE were parsed instead of refused; the test-only hook in debug builds could
be called by other apps. 7 new tests cover these, including long hostile messages run through every parser.
