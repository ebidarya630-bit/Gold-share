# GOLD SHARE

GOLD SHARE is the Android sharing app. Its first available transfer mode is **GOLD DROP**, for nearby device-to-device sharing. **GOLD HAND** is a planned second mode and will be developed only after GOLD DROP is complete and tested. It is being developed around two experiences:

- **GOLD TOUCH** — discover a nearby GOLD DROP device and establish a mutually approved connection.
- **GOLD HAND** — a planned gesture-driven sharing experience. Camera gesture recognition is not implemented yet.

## Try the web connection preview

GitHub Pages hosts a browser-only interaction simulator for the planned two-phone connection UI:

**https://ebidarya630-bit.github.io/Gold-share/**

The web preview is deliberately marked as a simulation. It does not scan for nearby phones, upload files, or transfer data.

## Android peer-to-peer prototype

The Android app now includes a first Nearby Connections implementation:

1. Install the same GOLD DROP build on two Android devices.
2. On phone A, open **GOLD DROP connection** and choose **Be discoverable**.
3. On phone B, open the same screen and choose **Find devices**.
4. Tap the discovered phone and approve the connection on both devices.
5. Choose a file and send it. The receiving phone can then choose where to save it.

The transport uses Google Play services Nearby Connections, which combines available local radios and supports offline peer-to-peer data exchange. The connection is encrypted by the Nearby Connections transport. Both users must approve the connection.

## Build

GitHub Actions builds a debug APK on pushes to `main`:

- Open **Actions → Android build**.
- Open the latest successful run.
- Download the `GOLD-DROP-debug` artifact.

## Important prototype limits

- Real device-to-device operation still needs testing on two physical Android phones, including Xiaomi HyperOS.
- Nearby Connections requires compatible Google Play services on both phones. Devices without Google Play services need a separate transport implementation.
- This first transfer screen runs while the app is open. It does not promise permanent background discovery. Android/OEM background restrictions remain in force.
- GOLD HAND camera-based hand tracking and the NameDrop-like top-edge interaction are not yet connected to the transport layer.
- Received files are staged in the app-specific Received folder; the receiver explicitly chooses a destination using Android's document picker.
- Do not use this prototype for sensitive files until security review, device testing, and release hardening are complete.

## Platform permissions

Permissions are requested only when the user starts nearby sharing. GOLD DROP does not request Accessibility, overlay, background location, or broad storage access. Android permission prompts and battery settings remain under the user's control.

See [Android permissions and platform notes](docs/ANDROID_PERMISSIONS.md).
