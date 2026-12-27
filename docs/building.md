# Building

You need JDK 21 and the Android SDK with platform 37.1.

```sh
./gradlew check              # tests, lint, screenshots
./gradlew check -Pcongressnavi.quick   # without the slow tests, as in the release workflow
./gradlew :app:assembleDebug
```

[tools/map](../tools/map/README.md) rebuilds the map (in German).

## Signing

The keystore is never in the repository. A `keystore.properties` next to it has `storeFile`, `storePassword`, `keyAlias` and `keyPassword`. `storeFile` is relative to that file.

```sh
./gradlew -Pcongressnavi.keystore.properties=/path/to/keystore.properties :app:assembleRelease
```

`congressnavi.releases.certificate` in `gradle.properties` is the SHA-256 of the only certificate that releases may have. Without the keystore everything but the release still builds.

## Signal logs

The settings of the app record a signal log. This sends one through the positioning of the current code and shows where it differs from the phone back then:

```sh
./gradlew -q :core:data:replay --args="/path/to/log.txt"           # as it was
./gradlew -q :core:data:replay --args="/path/to/log.txt no-taps"   # without the positions set by hand
```

A log and its replay tell where somebody was, so neither ever goes into the repository.

## Release

Write what is new below `## Unreleased` in `CHANGELOG.md` and commit it, then run this on `main` or on a branch that starts there:

```sh
tools/release.sh <version>
```

It runs all checks, raises the version, turns `## Unreleased` into the section of the version and asks before it pushes `main` and `release`. Then it waits for the workflow and verifies the APK of the draft. It needs `gh`, `ANDROID_HOME` and a clean checkout.

By hand it is raising `congressnavi` in `gradle/libs.versions.toml`, a section `## <version> (<date>)` in `CHANGELOG.md`, a commit and `git push origin main main:release`.

The [workflow](../.github/workflows/release.yml) runs all checks but the slow tests. At the same time it builds and signs the APK and verifies its certificate. If both succeed it drafts a release. Publish the draft by hand, GitHub then creates the tag `v<version>`. A version that already has a release or a draft is refused.

The release also gets a `latest.json`. The app reads it from the newest release that is neither a draft nor a pre-release, then offers the update. Phones find a new version within about 15 minutes after you publish it, the next time the app is opened. The names `latest.json` and `congress-navi-<version>.apk` must not change, installed apps look for them.

It needs two secrets. `SIGNING_KEYSTORE` is the PKCS12 keystore in Base64, `SIGNING_PROPERTIES` the content of `keystore.properties`. The workflow never runs for pull requests.
