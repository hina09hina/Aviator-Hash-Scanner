PATCH QA CHECKLIST

1) Single-image OCR without broad access
- Install the app on a clean Android device.
- Decline photo-library permission if prompted.
- Tap “Try sample screenshot”.
- Expected SHA-256: 2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824
- Confirm that the candidate appears, the inspector opens, and the report describes 64 hex characters / 256 bits / 32 bytes.

2) System Photo Picker
- Keep broad photo access denied.
- Tap “Choose image from gallery” and select any image containing the sample hash.
- Confirm one-off OCR works without READ_MEDIA_IMAGES being granted.

3) Automatic photo-library indexing
- Tap “Add sample to Photos (indexing test)”. This explicitly saves a demo PNG in Pictures/Aviator Hash Scanner.
- Grant “All photos” access.
- Tap “Index latest images”. The sample should be detected and added to the local index.
- Existing library backfill runs in background batches; it is not expected to finish instantly. WorkManager can defer background work based on Android system conditions.

4) Selected-photo access
- On Android 14+, change the app's access to selected photos only.
- Confirm the UI says “Limited access” and explains that only selected photos are visible.
- Select the sample photo and confirm the app can process the selected image.
- Change back to “All photos”; the app should reset its cursors and backfill the newly visible library.

5) SHA-256-only consistency
- Confirm Inspector and Compare accept exactly 64 hexadecimal characters.
- Confirm 32-character and 40-character strings are rejected; multiple 64-character hashes on one OCR line are both retained.
- Confirm no MD5, SHA-1, Ethereum-address, or other-length detection was introduced.

6) Permission verification
- In Android Studio, inspect the Merged Manifest for the release variant.
- Confirm READ_MEDIA_IMAGES and READ_MEDIA_VISUAL_USER_SELECTED are present as intended.
- Confirm android.permission.CAMERA and REQUEST_IGNORE_BATTERY_OPTIMIZATIONS are absent.

Build validation note
The shared environment could compile and run the standalone HashExtractor tests and parse the Android manifest, but it did not have an Android SDK and could not download the Gradle distribution due unavailable network access. Build and run the release variant in Android Studio before uploading to Play Console.
