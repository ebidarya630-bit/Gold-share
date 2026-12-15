# GOLD SHARE

GOLD SHARE is an Android nearby-sharing app with two planned experiences:

- **GOLD DROP** — the first mode being developed: discover nearby devices, approve a private session, and send or receive files.
- **GOLD HAND** — the second planned mode. It is intentionally not being developed until GOLD DROP is complete, stable, and tested on real devices.

## GOLD DROP experience

1. Install the same GOLD SHARE build on two Android devices.
2. On one phone, choose **Be discoverable**.
3. On the other phone, choose **Find devices**.
4. Select the nearby device. Both phones must approve the connection.
5. Once connected, either side can choose a file to send. The other side receives it and chooses where to save it.

The connected screen is designed around a clear two-way workflow: send a file, wait for incoming files, view transfer progress, and explicitly end the secure session.

## Interactive web preview

GitHub Pages hosts a browser-only simulator:

https://ebidarya630-bit.github.io/Gold-share/

The preview demonstrates the visual flow only. It does not scan for nearby phones or transfer real files.

## Android transport

The Android prototype uses Google Play services Nearby Connections for peer-to-peer discovery and data transfer. Both users must approve the connection. Compatible Google Play services are required on both devices.

## Current development scope

Only GOLD DROP is in active development. GOLD HAND gesture detection, camera-based interactions, and its transfer workflow are deferred until GOLD DROP has passed build checks and real-device testing.

## Build and testing

GitHub Actions runs an Android debug build when changes are pushed to `main`. A successful build is not a substitute for testing on two physical Android phones, including Xiaomi HyperOS devices.

Important remaining validation:
- Pairing and reconnecting two physical phones.
- Sending and receiving different file types and larger files.
- Handling interruptions, canceled transfers, duplicate filenames, and low storage.
- Verifying background discovery and receive behavior under Android and HyperOS battery restrictions.
- Reviewing security and privacy before production release.

## Platform permissions

Permissions are requested when the relevant sharing feature is used. GOLD SHARE does not require Accessibility, overlay, or broad storage permissions. Android permission prompts and battery settings remain under the user's control.

See [Android permissions and platform notes](docs/ANDROID_PERMISSIONS.md).
