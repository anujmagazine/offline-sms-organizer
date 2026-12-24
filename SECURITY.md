# Security policy

Offline SMS Organizer handles private messages and OTPs, so security reports are taken seriously.

## Reporting a vulnerability

Please **don't open a public issue** for a security problem. Use GitHub's private reporting instead:
**Security › Report a vulnerability** on this repository. You'll get a reply within a few days.

Please include the app version (Settings › About), your Android version, and steps to reproduce. Use made-up
messages and numbers only; never send real messages, OTPs or backup files.

## Supported versions

Only the latest release gets security fixes.

## What the app promises

- No internet access: the INTERNET permission is removed in the manifest.
- No message content, OTPs or phone numbers in logs.
- No Android cloud backup or device-to-device transfer of app data.
- Password-protected backups use AES-256-GCM with a key derived from the password (PBKDF2-HMAC-SHA256,
  310,000 iterations). The password is never stored.
- The yearly summary picture contains only counts, a date and a title: no names, phone numbers, amounts or message text.

A way to break any of these is a security bug, and so is a way for a received SMS or MMS to crash the app.
