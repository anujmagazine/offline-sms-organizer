# Contributing

The most useful help right now is **trying the app on a phone that isn't a Samsung**, and
[reporting](https://github.com/anujmagazine/offline-sms-organizer/issues/new/choose) what works and what doesn't. For code, see
[Build from source](README.md#build-from-source). Everyone taking part is expected to follow the [code of conduct](CODE_OF_CONDUCT.md).

Thanks for helping. A few rules keep the app true to its promise.

## Privacy rules (non-negotiable)

- **No internet.** Don't add the INTERNET permission, network libraries, analytics, crash reporters, ads or
  anything that phones home. The manifest removes INTERNET on purpose; keep it that way.
- **No message content in logs.** Log error types only: never message text, OTPs, phone numbers or links.
- **Never delete or change the phone's messages without asking**, and only when the app is the default SMS app.
- **Never change the default SMS app silently.** Always use Android's own dialog.

## Test data

Use only made-up data in tests and issues: phone numbers like `9000000001` or `+12025550101`, made-up bank
messages, and fake OTPs. Never paste real messages.

## Before a pull request

```
gradlew testDebugUnitTest lintDebug assembleDebug
```

All tests must pass. Add a test for each bug fix or new rule, including messages that must **not** be flagged.
Scam and spam rules are tuned to avoid false alarms on genuine bank, OTP and personal messages.

## Licence

By contributing you agree that your contribution is licensed under the GNU GPL v3 or later, like the rest of the
project.
