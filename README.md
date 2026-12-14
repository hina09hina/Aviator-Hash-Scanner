# Aviator Hash Scanner

An Android utility that uses on-device text recognition to find and inspect SHA-256 fingerprints visible in images. It supports one-off image selection, optional photo-library indexing, a local hash index, inspection, and comparison.

**This is a source-code repository.** It is not an APK download page and it does not provide any prediction or guarantee about game outcomes.

## Features

- Scan a selected image using Android Photo Picker.
- Optional background indexing of the photo library, subject to Android permissions.
- On-device OCR using Google ML Kit Text Recognition.
- Extract strict 64-character hexadecimal SHA-256 values (256 bits / 32 bytes).
- Store detected values and local media references in the app's local index.
- Inspect and compare detected values.
- Includes a sample image and unit tests for hash extraction.

## Build requirements

- Android Studio with Android SDK Platform 36 installed.
- JDK 17 or newer compatible with the Gradle and Android Gradle Plugin versions pinned in this repository. In Android Studio, use the bundled JBR or another supported JDK in **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK**.
- Internet access on the first build so Gradle can download its pinned distribution and dependencies.

Open this repository's root folder in Android Studio and allow Gradle Sync to finish.

### Build from Windows PowerShell

```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest

# Build a debug APK
.\gradlew.bat assembleDebug

# Build the release variant (unsigned unless you configure signing)
.\gradlew.bat assembleRelease
```

### Build from macOS / Linux

```bash
./gradlew testDebugUnitTest
./gradlew assembleDebug
./gradlew assembleRelease
```

Build outputs are written under `app/build/outputs/`. Gradle build outputs are intentionally excluded from Git.

## Release signing

Do not commit upload keys, keystores, passwords, signing property files, or Play Console credentials. Configure release signing locally in Android Studio or through private environment variables / an untracked properties file. The checked-in release build configuration does not contain signing credentials. An unsigned release APK is not ready for public installation; sign release APKs or generate a signed Android App Bundle using your own protected key.

## Permissions and privacy

The app requests image-library access for its optional whole-library indexing feature. A user can also scan an individual image through Android Photo Picker without granting broad library access. Review the in-app privacy text and the hosted privacy policy before publishing; they must accurately describe the exact behavior of the version you distribute.

The project currently declares `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED`, and legacy `READ_EXTERNAL_STORAGE` (up to API 32), as well as notification and boot-related permissions. It does not declare camera permission. Permission behavior and Google Play policy eligibility are separate from this source-code license.

## Tests and validation

Run `testDebugUnitTest` before publishing. Also install and test the app on supported Android versions, including the Photo Picker-only flow, limited-photo access, full-library indexing, permission changes, and background work. See [TESTING_README.txt](TESTING_README.txt).

**Build status of this uploaded snapshot:** the source archive was inspected and repository metadata was prepared, but a complete Android Gradle build was not verified in the preparation environment because it had no configured Android SDK and could not reach the Gradle distribution host. Do not describe this snapshot as build-verified until you successfully build and test it locally.

## License

The original project source code is released under the [MIT License](LICENSE). The MIT license does not grant rights to Decryptor trademarks or branding assets. Third-party libraries, the Gradle wrapper, and other bundled third-party components remain subject to their own licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Project identity

- App display name: **Aviator Hash Scanner**
- Android namespace: `com.hashlens.aviator`
- Application ID: `com.decryptor.aviatorhashscanner`
- Version in this source snapshot: `1.0.0` (version code `1`)
- Website / privacy policy: https://decryptor.net/privacy-policy/

The application ID is part of the installed app identity. Changing it later creates a different Android application for update/signing purposes.
