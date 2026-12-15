# GOLD SHARE

**GOLD SHARE is an Android application.** The native Android app is the product; there is no HTML simulator or web-app version.

## Two sharing experiences

### GOLD DROP — nearby file transfer

GOLD DROP is the primary sharing mode. It uses Google Play services Nearby Connections to discover nearby GOLD SHARE devices and transfer selected files directly between connected phones.

Current flow:
1. One phone chooses **Be discoverable** and the other chooses **Find devices**.
2. The phones request a connection and display an authentication code.
3. Both people compare the codes and approve the connection.
4. Either connected phone can select files using Android's document picker.
5. The receiving phone gets transfer progress and can save received files.

Background presence is a separate, user-started feature. Android and device-manufacturer battery policies can pause or stop background discovery. Background presence is not a promise of unattended file transfer.

### GOLD HAND — gesture-assisted handoff

GOLD HAND is a separate gesture-based transfer mode.

1. Select a file inside GOLD HAND, or use Android's Share action from Gallery, Photos, Files, or another compatible app.
2. The sender chooses **Prepare to send** and the receiver chooses **Ready to receive**.
3. Both phones establish and approve a Nearby connection using the displayed authentication digits.
4. The sender makes a fist in front of the **sender phone's** camera to present the selected file.
5. The receiver opens a palm in front of the **receiver phone's own camera** to authorize the handoff.
6. The sender transfers the file; the receiver can open, save, or share it from GOLD HAND.

Gesture recognition runs on-device after the MediaPipe model is downloaded and cached on first use. The first download needs internet. Camera access is limited to an explicitly active foreground GOLD HAND session. Android does not allow this app to silently inspect arbitrary screens in other apps; sharing from those apps must use their Android Share action or the in-app picker.

## Platform and privacy

- Native Android implementation using Kotlin and Jetpack Compose.
- Minimum Android version: API 26 (Android 8.0).
- Nearby transfer requires compatible Google Play services on both phones.
- GOLD RADAR shows discovered device presence, not physical distance, direction, or signal-strength ranging; marker positions are a visual layout only.
- Each file is currently limited to 250 MB. Interrupted transfers cannot yet resume from the last byte; users must retry the file.
- GOLD DROP and GOLD HAND keep local transfer history on the device. GOLD DROP received files can be opened, shared, or saved from its received-files list.
- GOLD HAND sends multiple selected files sequentially after the receiver's open-palm gesture and retains a local history across app restarts.
- Camera is used only for an active GOLD HAND session.
- The app does not request Accessibility or overlay permissions for the current feature set.
- Android permission prompts and background-execution restrictions remain under user and system control.

## Build

GitHub Actions builds both debug and release APKs on pushes and pull requests to `main`. The release APK is signed only when all four signing secrets are configured; otherwise CI produces an unsigned release APK for validation.

Open the **Actions** tab in this repository, select the latest **Android build** run, and download the `GOLD-SHARE-Android-APKs` artifact after the run succeeds.

## Release-readiness checklist

A successful CI build is not the same as a production release. Before publishing, validate on at least two physical Android phones:

- Discovery, secure connection approval, and bidirectional transfers, including radar selection and multi-file queues.
- Photos, videos, documents, multiple files, large files, duplicate names, and interrupted transfers.
- Cancel/retry behavior, storage limits, and cleanup.
- GOLD HAND gesture accuracy in different lighting, distances, and hand positions.
- First-run model download, offline relaunch, Xiaomi HyperOS behavior, and permission-denial recovery.
- Battery use, privacy disclosures, accessibility, localization, and release signing.

GOLD DROP remains the primary mode. GOLD HAND is an additional transfer experience and must not compromise GOLD DROP stability.


## Release signing setup

Configure these GitHub Actions repository secrets before expecting an installable signed release APK:

- ANDROID_KEYSTORE_BASE64: Base64-encoded private release keystore.
- ANDROID_KEYSTORE_PASSWORD: Keystore password.
- ANDROID_KEY_ALIAS: Signing key alias.
- ANDROID_KEY_PASSWORD: Key password.

Never commit the keystore or passwords to the repository. Keep an offline backup of the keystore and its passwords: future updates must be signed with the same key. If the key is lost, Android will not accept an in-place update signed with a different key.

The workflow verifies the signature when signing secrets are present. Without them, the release output is unsigned and is not suitable for distribution as the final app.
