<p align="center">
  <img src="brand/mark-primary.svg" width="96" height="96" alt="Nostos mark">
</p>

<h1 align="center">Nostos for Android</h1>

<p align="center"><strong>Your library in your pocket, with or without a connection.</strong></p>

The native mobile app for [Nostos](https://nostos.page). Read your books, listen
to your audiobooks and keep the lines that matter. Everything lands in the same
library you write from.

It works with Nostos Cloud and with a self-hosted server. Android comes first.
The shared code is built so that an iOS app can follow.

## Status

Planning. There is no app to install yet.

| Document | What it answers |
| --- | --- |
| [Plan](docs/plan.md) | What we build, in which order, and when a step is done |
| [Architecture](docs/architecture.md) | Stack, modules, data and sync, and why |
| [Server contract](docs/server-contract.md) | What the app needs from Nostos |
| [Design](docs/design.md) | How it should look and feel, and what "polished" means |
| [Release](docs/release.md) | Google Play, direct APK, F-Droid, and later the App Store |
| [Performance](docs/performance.md) | Speed budgets, Baseline Profile, profiling and battery protocol |
| [Releasing](docs/releasing.md) | Signing key, GitHub secrets and cutting a signed alpha |

Work is tracked in this repository's issues, grouped by milestone.

## Build

You need JDK 17 and Android SDK platform 37.2 with build-tools 37.0.0.

```sh
export JAVA_HOME=/home/dev/.jdks/temurin-17 ANDROID_HOME=/home/dev/Android/Sdk
./gradlew :shared:jvmTest
./gradlew check :android:assembleDebug
$ANDROID_HOME/build-tools/37.0.0/aapt2 dump badging android/build/outputs/apk/debug/android-debug.apk | head
./gradlew --stop
```

## License

GPL-3.0-or-later. The Nostos name and logo are covered by the
[Nostos trademark policy](https://github.com/Christian-Gennari/Nostos/blob/main/TRADEMARK.md).
