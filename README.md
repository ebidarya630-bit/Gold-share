# GOLD SHARE

GOLD SHARE is a nearby file-sharing app. Its sharing experiences are:

- **GOLD DROP** — the only active development scope in this release cycle.
- **GOLD HAND** — a separate gesture-based experience, deliberately deferred until GOLD DROP is complete and validated.

## GOLD DROP workflow

1. Install GOLD SHARE on both Android phones.
2. On one phone, choose **Be discoverable**; on the other, choose **Find devices**.
3. Select the peer and approve the connection on both phones.
4. Either connected phone can select one or multiple files to send.
5. The receiving phone sees transfer progress, receives the file into the app's private Received folder, and chooses where to save it.
6. Recent transfer outcomes are kept locally on the device. Active transfers can be canceled and the secure session can be ended explicitly.

## Background presence

A user-started foreground service can keep one Nearby advertising or discovery mode active and can receive files after the user accepts a connection request from its notification. Android and device-vendor battery policies may stop or restrict this service. Background sending still requires a user-selected file and is not an unattended file-sharing feature.

## Android transport and requirements

The Android app uses Google Play services Nearby Connections for peer discovery and peer-to-peer data transfer. Both phones need compatible Google Play services. The Android permission prompts, notification permission, and battery/autostart settings remain under the user's control.

## Interactive web preview

https://ebidarya630-bit.github.io/Gold-share/

The browser preview is a visual simulator only. It does not discover Android devices or transfer real files.

## Release gate

GOLD DROP is not considered production-ready until:
- The Android debug build succeeds.
- Two physical phones complete bidirectional connection and file-transfer tests.
- Multi-file, cancellation, duplicate filenames, large files, low-storage, and interrupted-transfer behavior are checked.
- Background receive behavior is tested under Android and Xiaomi HyperOS restrictions.
- Security, privacy, and cleanup behavior are reviewed.

GOLD HAND development must not begin before GOLD DROP passes these gates.
