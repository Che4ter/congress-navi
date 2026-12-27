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

## Release

1. Raise `congressnavi` in `gradle/libs.versions.toml`.
2. Add a section `## <version> (<date>)` to `CHANGELOG.md`. It becomes the text of the release.
3. Commit, then start the release with `git push origin main:release`.

The [workflow](../.github/workflows/release.yml) runs all checks but the slow tests. At the same time it builds and signs the APK and verifies its certificate. If both succeed it drafts a release. Publish the draft by hand, GitHub then creates the tag `v<version>`. A version that already has a release or a draft is refused.

The release also gets a `latest.json`. The app reads it from the newest release that is neither a draft nor a pre-release, then offers the update. Phones find a new version within about 15 minutes after you publish it, the next time the app is opened. The names `latest.json` and `congress-navi-<version>.apk` must not change, installed apps look for them.

It needs two secrets. `SIGNING_KEYSTORE` is the PKCS12 keystore in Base64, `SIGNING_PROPERTIES` the content of `keystore.properties`. The workflow never runs for pull requests.
