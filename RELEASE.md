# Release process

A release is a `v<x.y.z>` tag. `.github/workflows/release.yml` builds, signs and publishes it.

## 1. Bump the version

Edit `versionCode` and `versionName` in `app/build.gradle.kts`.

## 2. Write the release notes

1. Add a `## v<x.y.z>` section at the top of `CHANGELOG.md`. The `publish` job uses it as the release body and fails without it.
2. Optional store note: `fastlane/metadata/android/en-US/changelogs/<arm64VersionCode>.txt`, at most 500 characters. The arm64 version code is `versionCode × 10 + 1`.
3. Check both commands pass:
   ```bash
   bash scripts/check-changelog.sh check
   bash scripts/check-changelog.sh extract v<x.y.z>
   ```

## 3. Commit, tag, push

```bash
git add app/build.gradle.kts CHANGELOG.md
git commit -m "Bump to v<x.y.z>"
git tag v<x.y.z>
git push origin main v<x.y.z>
```

The tag starts these jobs:

1. `build` builds and signs the `full`, `terminal` and `storage` packages for `arm64`, `armv7` and `x64`.
2. `publish` runs in the `signing` GitHub Environment, writes a build-provenance attestation and `SHA256SUMS`, and creates the GitHub release. If the environment has a required reviewer, the run waits for that approval.

CI does not run the unit tests. Run them before you tag:

```bash
./gradlew testDebugUnitTest :app:testArm64FullDebugUnitTest
```

If one package fails to build, nothing is published. Use **Re-run failed jobs** on the run.

## 4. Verify

- The release is not a draft, its body matches `CHANGELOG.md`, and `SHA256SUMS` matches the downloads.
- `apksigner verify --verbose` succeeds on each APK.

## Signing

The workflow reads the keystore and passwords from repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Never commit the keystore.

## Dependency verification

`gradle/verification-metadata.xml` pins a SHA-256 for every external Gradle artifact. After a dependency change, regenerate it and review the diff:

```bash
./gradlew --write-verification-metadata sha256 \
  :app:assembleArm64FullDebug testDebugUnitTest :app:testArm64FullDebugUnitTest lintDebug \
  --console=plain
git diff gradle/verification-metadata.xml
```

## Native binaries

- Never commit a binary. `scripts/check-no-committed-binaries.sh` checks this in CI and in `scripts/preflight.sh`.
- Build native code from source, and pin every downloaded source by commit or SHA-256.

## Tool versions

`.github/actions/setup-toolchain/action.yml` pins the JDK, NDK, Rust, `cargo-ndk`, Go and `gomobile` versions.
