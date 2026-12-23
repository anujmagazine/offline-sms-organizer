# Offline SMS Organizer

A private, offline SMS app for Android. It's a replacement for Microsoft SMS Organizer, which is being retired.

- Copies your existing SMS history safely: read-only, duplicates skipped, exact timestamps kept
- Sorts messages into Personal, Transactions, OTP, Promotions and Spam using offline rules
  (including India's DLT sender suffixes -P/-S/-T/-G)
- One-tap OTP copy from the notification, the OTP tab or the message
- **Money:** monthly spending and income from bank SMS, upcoming bills with due dates, and bill reminders,
  all worked out on the phone
- **Scam warnings** for common Indian SMS scams (fake KYC/account-block, power disconnection, e-challan and
  parcel links, app-file links, OTP and PIN tricks, prizes and job offers), all checked on the phone.
  Links show their real website before opening, and OTP notifications say "Never share this code"
- **Call and screen-sharing scam protection:** an OTP that arrives during a phone or WhatsApp call gets a loud
  "On a call? Don't share this OTP" warning, and an optional setting hides the app from screen-sharing apps,
  screen recordings and screenshots
- Optional archiving of old OTPs (hidden, never deleted, restorable)
- Receives picture and group messages (MMS) with photos, downloaded by Android itself (the app still has no internet access)
- Full-text search, dual SIM, block senders, fingerprint app lock
- Not copied by Google backup or phone-to-phone transfer: messages leave the phone only in backup files you make
- XML backup and restore, compatible with "SMS Backup & Restore", plus optional weekly automatic backups
  that keep only the last few files
- Optional password-protected backups (AES-256-GCM, key from your password; the password is never stored)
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
| `core` | Pure Kotlin: sender addresses, OTP extraction, categorizer, bank/bill SMS parser |
| `data` | SQLite database (FTS4 search), sender rules, preferences |
| `sms` | Phone SMS database access, sync, sending/receiving, receivers |
| `backup` | XML import/export, weekly backup worker |
| `notify` | Notification channels and actions (Copy OTP, Reply, Mark read), bill reminders |
| `ui` | Jetpack Compose screens |

The phone's SMS database (Android's Telephony provider) stays the master copy. The app's own database adds
categories, OTPs, search, sender choices, and messages imported from backup files.

## Known limitations

MMS (pictures and group messages) can be received but not sent yet. RCS isn't available to third-party apps. Spending totals are approximate: they depend on the
bank sending an SMS in a recognised format. Scam warnings are a helper, not a guarantee: they look only at the
message itself (no online lookups), so they can miss a new kind of scam or occasionally warn about a genuine message.
