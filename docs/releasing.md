# Releasing

This guide is for the owner. It covers the release keystore, the GitHub
Actions secrets, cutting a signed alpha release and checking the APK on a
physical phone. The channel plan is in [release.md](release.md).

## 1. Create the release keystore outside the repository

Never create or store a keystore inside the repository. Create it in a private
directory outside the checkout, for example `~/keys/nostos-android`:

```sh
mkdir -p ~/keys/nostos-android
chmod 700 ~/keys/nostos-android
keytool -genkeypair \
  -v \
  -keystore ~/keys/nostos-android/nostos-release.jks \
  -alias nostos-release \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storetype PKCS12
```

Use a long random password from a password manager. Keep the alias
(`nostos-release`), the keystore password and the key password. With PKCS12 the
key password is normally the same as the keystore password.

The repository `.gitignore` already ignores `*.jks`, `*.keystore` and
`keystore.properties`. Check `git status` before every commit to be sure no key
material is staged.

## 2. Make an encrypted offline backup

If the release key is lost, nobody can update an installed direct APK without
reinstalling. Make at least one encrypted offline copy and test that it
restores:

```sh
# Example with age; gpg or an encrypted archive works too.
age -r "<your-offline-backup-public-key>" \
  -o ~/keys/nostos-android-backup.tar.age \
  ~/keys/nostos-android/nostos-release.jks
```

Store the encrypted backup on an offline USB drive or in a password manager's
encrypted file storage, separate from the phone and laptop. Store the
passwords in the password manager, not in the same file as the keystore.
Periodically restore the backup to a temporary directory and run
`keytool -list -keystore ...` to prove it still opens.

## 3. Configure the four GitHub Actions secrets

Base64-encode the keystore without line breaks:

```sh
base64 -w0 ~/keys/nostos-android/nostos-release.jks > /tmp/nostos-release.jks.b64
# macOS: base64 -i ~/keys/nostos-android/nostos-release.jks -o /tmp/nostos-release.jks.b64
```

Set these repository secrets under **Settings → Secrets and variables →
Actions**, or with `gh secret set`:

| Secret | Value |
| --- | --- |
| `NOSTOS_KEYSTORE_BASE64` | contents of `/tmp/nostos-release.jks.b64` |
| `NOSTOS_KEYSTORE_PASSWORD` | keystore password |
| `NOSTOS_KEY_ALIAS` | `nostos-release` (or your chosen alias) |
| `NOSTOS_KEY_PASSWORD` | key password |

```sh
gh secret set NOSTOS_KEYSTORE_BASE64 < /tmp/nostos-release.jks.b64
gh secret set NOSTOS_KEYSTORE_PASSWORD
gh secret set NOSTOS_KEY_ALIAS
gh secret set NOSTOS_KEY_PASSWORD
rm -f /tmp/nostos-release.jks.b64
```

The release workflow decodes the keystore into `${{ runner.temp }}` (outside
the checkout), uses it only for the Gradle build, and deletes it in an
`if: always()` cleanup step. It fails fast with an actionable message if any of
the four secrets is missing.

Local release builds do not need these secrets. Without them,
`./gradlew :android:assembleRelease` produces an unsigned release APK for
testing R8 and the Baseline Profile. With them, the same command signs the APK:

```sh
export NOSTOS_KEYSTORE_PATH=~/keys/nostos-android/nostos-release.jks
export NOSTOS_KEYSTORE_PASSWORD='...'
export NOSTOS_KEY_ALIAS=nostos-release
export NOSTOS_KEY_PASSWORD='...'
./gradlew --no-daemon :android:assembleRelease
```

You can also pass `-PnostosVersionName=0.1.0-alpha.1 -PnostosVersionCode=42`
to override the default `0.1.0` / `1`.

## 4. Tag and cut an alpha release

Start from a green `main` with the milestone gate ready. The tag drives the
version name; the workflow strips the leading `v` and uses the git commit count
as the Android `versionCode` unless `version_code` is supplied.

```sh
git fetch origin
git switch main
git pull --ff-only
git tag -a v0.1.0-alpha.1 -m "Nostos for Android 0.1.0-alpha.1"
git push origin v0.1.0-alpha.1
```

The tag push starts `.github/workflows/release.yml`. You can also run the
workflow manually from **Actions → Release → Run workflow** with an optional
`tag` and `version_code`.

The workflow:

1. verifies the four signing secrets,
2. decodes the keystore outside the workspace,
3. runs `./gradlew --no-daemon check :android:assembleRelease :android:bundleRelease`,
4. verifies the APK signature with `apksigner verify --verbose` and checks
   that `assets/dexopt/baseline.prof` and `baseline.profm` are packaged,
5. renames the artifacts to `nostos-android-<version>.apk`,
   `nostos-android-<version>.aab` and `mapping-<version>.txt`,
6. writes `SHA256SUMS.txt`,
7. generates release notes with commits since the previous tag, install and
   verification steps, and the checksum table,
8. publishes the GitHub Release, marking it as a prerelease automatically when
   the tag contains `-alpha`, `-beta` or `-rc`.

## 5. Verify the downloaded APK and run the milestone gate

Download the APK and `SHA256SUMS.txt` from the GitHub Release page, then:

```sh
sha256sum -c SHA256SUMS.txt
# macOS: shasum -a 256 -c SHA256SUMS.txt
```

Optionally verify the signature locally:

```sh
$ANDROID_HOME/build-tools/37.0.0/apksigner verify --verbose nostos-android-0.1.0-alpha.1.apk
```

Install it on the owner's phone:

```sh
adb install -r nostos-android-0.1.0-alpha.1.apk
```

Then run the milestone gate on the physical phone, not only an emulator. For
milestone 1 (Read):

1. Pair with Nostos Cloud or a self-hosted server.
2. Download a book, turn on airplane mode, restart the app and read a chapter.
3. Make a highlight, kill the app, reopen it and confirm nothing is lost.
4. Reconnect and confirm the position and highlight appear on the web with no
   prompt.

Record the result on the release issue. Issue #17 is complete only after the
tagged signed alpha is installed on the owner's phone and the milestone gate
passes there.
