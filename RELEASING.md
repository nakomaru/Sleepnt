# Releasing

## A test build you can install right now

```bash
export ANDROID_HOME=/path/to/android-sdk
./gradlew assembleBeta          # app/build/outputs/apk/beta/app-beta.apk
```

The `beta` build is not debuggable and not minified, and is signed with the **public** test key in `app/debug.keystore`.
That means every build installs over the last one, but it also means anyone could sign an "update" for it. Use it for
testing, not for real distribution. Pushing a `v*` tag runs `.github/workflows/release.yml`, which publishes this APK
and a `SHA256SUMS` file as a GitHub release.

## F-Droid

F-Droid builds from source and signs with its own key, so it needs **no keystore from you**.

1. Pick the permanent repository URL and fill in the two `TODO`s in `fdroid/app.sleepnt.yml`.
2. Tag the release (`git tag v0.2.0 && git push --tags`). `versionCode` and `versionName` live in `app/build.gradle.kts`.
3. Run `./gradlew assembleRelease && scripts/verify-fdroid.sh app/build/outputs/apk/release/app-release-unsigned.apk`.
4. Open a merge request against https://gitlab.com/fdroid/fdroiddata adding `metadata/app.sleepnt.yml`
   (copy of `fdroid/app.sleepnt.yml`). The store listing text, screenshots and icon come from `fastlane/`.
5. Bump `versionCode` for every release; add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

If you also want your own signed APKs (GitHub, IzzyOnDroid), create a keystore **outside the repo**, then set
`SLEEPNT_KEYSTORE`, `SLEEPNT_KEYSTORE_PASSWORD`, `SLEEPNT_KEY_ALIAS`, `SLEEPNT_KEY_PASSWORD` and run `assembleRelease`.
Keep that keystore forever: users can only update to builds signed with the same key.

## Regenerating assets

* Icons: `python3 tools/gen_icons.py && NODE_PATH=$(npm root -g) node tools/render_icons.js`
* Store screenshots: `./gradlew testDebugUnitTest --tests '*ScreenshotTests*' --tests '*EditorScreenshotTest*'`
  writes PNGs to `app/build/screenshots/`.

## Supply chain

The Gradle wrapper is pinned to a SHA-256 (`distributionSha256Sum`) and CI validates the wrapper jar. Dependencies
come from Google Maven and Maven Central only. Dependabot proposes updates weekly. Gradle dependency verification
(`gradle/verification-metadata.xml`) is a worthwhile next step; it is not enabled yet.
