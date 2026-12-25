# Changelog

Every version, with the bugs that were fixed. All dates are in December 2026.

## 0.11.2 (25 December)

Third full review, looking for problems on phones other than the author's.

**Fixed: security**
- A link such as `https://evil-site.com\@sbi.co.in` was checked as sbi.co.in, but browsers open evil-site.com.
- Links could dodge the checks with a dot after the website name, or a number address written in an unusual way. Some links
  to app files (APK) weren't spotted either.
- An app file attached to a picture message could be disguised with another name or type. The app now looks inside the file.
- A foreign number ending in the same 10 digits as one of your contacts could show that contact's name.
- A sender name containing a comma was treated as a group chat, which skipped the spam check.
- Very long text in a picture message or backup file could freeze or crash the app.
- One odd message could stop later ones from being copied.
- With the app lock on, messages could still be seen in the Recents preview (Android 13 and newer).
- Broken data sent by another app could crash the app.
- The app now accepts only web addresses for picture message downloads.
- Deleting a picture message from the phone now checks its date as well as its ID, as for SMS.
- Copies of opened attachments are now cleared from the app's temporary storage after a day.

**Fixed: messages**
- Opening a second `sms:` link kept the first one's number and text, so a message could go to the wrong person.
- Tapping **Send** twice in New message could send twice.
- A message being sent when the phone restarted showed "Sending…" forever. It now shows as not sent, so you can retry.
- OTPs like "123-456", and codes followed by a comma or colon, weren't recognised.
- In Preview mode, messages read in your other SMS app stayed unread here.
- In Preview mode, a slow phone could miss a new message until later.
- A failed reply from a notification left it stuck on "sending", and marked the conversation read.
- Picture messages from hidden senders weren't shown, and failed downloads were retried too quickly.
- Numbers pasted with invisible characters were refused.
- If Android replaces a damaged database, all messages on the phone are copied again.
- Some genuine bank and company websites were called fake.

**Fixed: other phones and screens**
- Crash when a phone doesn't have a settings screen, contacts app or Files app that the app tries to open.
- Crash in Upcoming when one SMS had two flights, or one PNR had two trains.
- **Make default** and **Allow notifications** did nothing if Android no longer showed its question.
- Some phones refuse to store or list which SIM a message used. Messages are now saved and read anyway.
- With large text or a small screen, Send could be out of reach, and some text and buttons were cut off.
- Warnings and links were hard to read in dark mode.
- Going back to the message list lost your place.
- A backup that failed because the phone lost its secure key could leave an empty file.
- Settings now has battery advice for Xiaomi, OPPO, realme, OnePlus, vivo, Huawei and HONOR phones, not just Samsung.

## 0.11.1 (24 December)
Less work in the background, to save battery:
- As the default SMS app, saving a new message made the app read the last day's messages again. It no longer does.
- Messages already copied aren't sorted and checked for scams a second time.
- Lists and reminders are worked out again only when something has changed.
- The weekly backup waits while the battery is low.

## 0.11.0 (24 December)
- New: a small hidden surprise in Settings, for the end of the year. 🎉

## 0.10.0 (24 December)
- New: **Upcoming**. Trains, flights, buses and appointments from your SMS, together with bills, with reminders. Handles
  cancellations and new times, and you can change or remove entries.
- Fixed: a message from a new conversation could land out of sight above the top of the home screen.

## 0.9.2 (23 December)

Second full review of the code, before announcing the app.

**Fixed: messages**
- A new message could be missed in Preview mode. Android reuses the ID of the newest SMS once it's deleted, so a new
  message could arrive with an ID the app thought it had already copied. Messages missed since the day before the update
  are picked up automatically; for older ones use **Settings › Re-scan phone**.
- For the same reason, deleting an old message could have removed a different, newer one from the phone. A message is now
  deleted from the phone only if both its ID and its date match.
- Deleting a conversation also deleted its archived OTPs without saying so. They're now kept.
- A scam-like message from someone in your contacts was moved to Spam without a notification. It now stays in your inbox,
  still with its warning.
- **Re-sort all messages** could move group chats out of Personal.
- "Every message on the phone is in the app" compared only totals, which could hide a missing message. It now checks each one.
- Sending could fail after the remembered SIM was taken out of the phone.
- Text you were typing could be lost when a new message arrived in the same conversation.
- On phones with two SIMs, replying from a notification could use the wrong SIM. It now uses the SIM that received the
  message.
- Your own number could show up as a member of group chats until the app was restarted.
- Links such as `sms:12345?body=START` opened the app without the text.

**Fixed: other**
- The Money screen stayed empty on Android 12 and 13. The automatic build now checks for calls that older Android
  versions don't have.
- The app lock could be skipped if the phone's theme or language changed while the app was in the background.
- Search didn't find amounts written like "₹500", or many words in Hindi and other Indian languages.
- **Copy text** on an OTP message showed the code in Android's clipboard preview.
- A weekly backup that kept failing said nothing. It now sends a notification.

## 0.9.1 (23 December)
- Fixed: on some Samsung phones the app didn't notice it was the default SMS app, so **Make default** did nothing and
  replying, downloading picture messages, and marking read or deleting on the phone were blocked.

## 0.9.0 (23 December)
- New: optional glass look.

## 0.8.2 (23 December)
- Corrected the in-app note about checking the internet permission.

## 0.8.1 (23 December)

First security review of the whole code. Fixed:
- A long, specially made SMS could crash the app through the link checker.
- Samsung Smart Switch and similar tools could copy the app's messages to another phone.
- Retrying a failed message while another app was the default deleted it.
- An unexpected error in background work could crash the app.
- App files (APK) attached to picture messages could be opened.
- Backup files with a DOCTYPE were parsed instead of refused.
- The test-only hook in debug builds could be called by other apps.

Also new: warnings for links that hide the real website after an @ or use look-alike letters.

## 0.8.0 (23 December)
- New: warning when an OTP arrives during a call, and **Hide from screen sharing**.

## 0.7.0 (23 December)
- New: scam warnings, sender labels, and a check before any link opens.

## 0.6.1 (20 December)
- Spending totals no longer appear on the home screen.
- Fixed: the app lock was skipped when Android restarted the app; Reply was offered when the app couldn't send; typed text
  was lost if sending failed; an empty backup could push out a good one; a failed backup left a broken file behind.

## 0.6.0 (20 December)
- New: password-protected backups, and keeping only the last few backup files.
- Fixed: turning on weekly backup made two files at once.

## 0.5.0 (20 December)
- New: receiving picture and group messages (MMS).

## 0.3.0 and 0.4.0 (20 December)
- New: Money screen, bill reminders and OTP archiving.
- Fixed: a text rule that worked on a computer but not on Android stopped bank messages from being read.

## 0.2.0 (12 December)
- New: notifications and unread badge in Preview mode.

## 0.1.0 (12 December)
- First version.
