# Release

## Names

| Where | Name |
| --- | --- |
| Repository | `nostos-mobile` |
| Under the icon | Nostos |
| Application id | `page.nostos.app`, permanent after the first upload |

## Channels

1. **GitHub Releases**, a signed APK from the first usable build. Direct APKs include an in-app updater (Settings → App updates) that checks GitHub Releases, verifies the APK's SHA-256 checksum, and launches Android's package installer via `REQUEST_INSTALL_PACKAGES`.
2. **Google Play**, internal test, then closed test, then production. Before uploading to Play, strip `REQUEST_INSTALL_PACKAGES` from the Play build variant (`tools:node="remove"`) so updates come through Play instead.
3. **F-Droid**, after 1.0. The app has no proprietary libraries, so this stays possible.

F-Droid normally signs with its own key, so people cannot switch between it and
another channel without reinstalling. Use a reproducible build with our key if
that proves practical.

Owner submission pack, listing copy, privacy/data-safety and F-Droid audit:
[store-listing.md](store-listing.md). Metadata and graphics:
[fastlane/metadata/android](../fastlane/metadata/android/).

## Google Play

Only the owner can do these, because they need identity and payment:

- [ ] Choose account type and pay the registration fee
- [ ] Verify identity
- [ ] Recruit testers

**Account type.** A personal account created after 13 November 2023 must run a
closed test with at least 12 testers, opted in for 14 days in a row, before it
can ask for production access
([Google](https://support.google.com/googleplay/android-developer/answer/14151465)).
Organisation accounts are reported to be exempt but need a registered business
and a D-U-N-S number. Unless a business already exists, use a personal account
and invite testers from Nostos users.

**Payments.** Google allows an app where people sign in to use something they
paid for elsewhere, as long as nothing is sold in the app
([Google](https://support.google.com/googleplay/android-developer/answer/10281818)).
So the app has no prices, no upgrade button and no link to checkout.
Pages that the app opens count too. The Cloud pairing and sign-in pages must not
lead to a checkout when they are opened from the app. Read the
policy again before submission, because it changes often.

**Submission also needs:** a demo server and pairing instructions for the
reviewer, a privacy policy that covers the app, the data safety form, the
foreground service declaration for media playback, content rating, screenshots
and a feature graphic.

**Developer verification.** Google is rolling out identity checks for apps
installed outside Play, with global expansion planned for 2027
([Google](https://developer.android.com/developer-verification)). Register the
application id and signing key when the account is opened, so that direct APKs
keep installing.

## Signing

Google Play App Signing holds the Play key. The key for direct APKs is ours. If
it is lost, nobody can update without reinstalling. Keep it out of the repository, with one
offline copy.

## iOS, later

Needs an Apple Developer membership and a Mac for builds. The App Store's terms
conflict with the GPL for code owned by others, so outside contributions need the
same contributor agreement as Nostos before they are merged.
