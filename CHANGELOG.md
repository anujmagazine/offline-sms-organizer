# Changelog

Every version, with the bugs that were fixed. All dates are in December 2026.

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
