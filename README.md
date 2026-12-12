# Offline SMS Organizer

A private, offline SMS app for Android. It's a replacement for Microsoft SMS Organizer, which is being retired.

- Copies your existing SMS history safely: read-only, duplicates skipped, exact timestamps kept
- Sorts messages into Personal, Transactions, OTP, Promotions and Spam using offline rules
  (including India's DLT sender suffixes -P/-S/-T/-G)
- One-tap OTP copy from the notification, the OTP tab or the message
- Full-text search, dual SIM, block senders, fingerprint app lock
- XML backup and restore, compatible with "SMS Backup & Restore", plus optional weekly automatic backups
- **No internet permission.** Android itself guarantees the app can't send data anywhere.

See [USER-GUIDE.md](USER-GUIDE.md) for installing, migrating, backing up and switching the default SMS app.

## Build

Requirements: JDK 17 and the Android SDK (platform 36).

```
gradlew assembleRelease      # APK in app/build/outputs/apk/release/
gradlew testDebugUnitTest    # unit tests (JVM + Robolectric)
```

To sign with your own key, copy `keystore.properties.example` to `keystore.properties`.
Without it, release builds are signed with the debug key.

## Structure

| Package | What's in it |
|---|---|
| `core` | Pure Kotlin: sender addresses, OTP extraction, categorizer |
| `data` | SQLite database (FTS4 search), sender rules, preferences |
| `sms` | Phone SMS database access, sync, sending/receiving, receivers |
| `backup` | XML import/export, weekly backup worker |
| `notify` | Notification channels and actions (Copy OTP, Reply, Mark read) |
| `ui` | Jetpack Compose screens |

The phone's SMS database (Android's Telephony provider) stays the master copy. The app's own database adds
categories, OTPs, search, sender choices, and messages imported from backup files.

## Known limitations

MMS (pictures/group messages) and RCS aren't supported. Bill reminders and spending insights are planned.
