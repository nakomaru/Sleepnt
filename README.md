# Sleepn't

<img src="docs/icons/ic_launcher.png" width="96" align="right" alt="Sleepn't icon">

An Android alarm clock for people who sleep through alarms. It keeps ringing until you've proven you're awake, then checks again a few minutes later.

* **Mission chains:** math, typing, shake, steps, light level, QR/barcode, voice, photo-match ("go find this spot"), pattern memory, and **19 quick games**, chained with repeats and per-step difficulty (easy-to-hard, shuffled, or in your order).
* **Wake check:** a light buzz and one big button a few minutes after you dismiss the alarm. Miss it and the alarm rings again, no snoozing.
* **Guard and oath:** an alarm can be protected from edits shortly before it rings. A long random oath (typed or dictated, typos forgiven) gets you past it, or skips a wake check.
* **Nightmare Survivors:** a bite-sized survival roguelite. Pick a character and a stage, then level up your weapons as you go.
* Snooze limits, enforced alarm volume with a fade-in, your own music, pre-alarm skip, history, five app icons.
* **Tabs:** Alarms, Missions (switch missions and games on or off), Games, History, Settings. Nothing is locked; everything is free.
* **No internet permission, no tracking, no Google libraries.** GPL-3.0-or-later, built for F-Droid.

|  |  |  |
|---|---|---|
| ![Alarms](fastlane/metadata/android/en-US/images/phoneScreenshots/1_alarms.png) | ![Chain](fastlane/metadata/android/en-US/images/phoneScreenshots/2_mission_chain.png) | ![Survivors](fastlane/metadata/android/en-US/images/phoneScreenshots/3_survivors.png) |

## Install

Grab the APK from the [latest release](../../releases/latest). It's a test build signed with a public key, so it installs over the previous one but isn't for real distribution; see [RELEASING.md](RELEASING.md). **First thing to do on your phone:** Settings → *Reliability checklist*, then *Ring a test alarm* with the screen locked.

## Build and test

Needs JDK 17+ and the Android SDK (platform 37.1, build-tools 37).

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew testDebugUnitTest      # 230+ tests, no device needed
./gradlew lintDebug
./gradlew assembleBeta           # installable APK
scripts/verify-fdroid.sh app/build/outputs/apk/beta/app-beta.apk
```

See [DESIGN.md](DESIGN.md) for how it works and, importantly, what has and hasn't been verified. Also: [PRIVACY.md](PRIVACY.md), [CHANGELOG.md](CHANGELOG.md), [THIRD_PARTY.md](THIRD_PARTY.md).
