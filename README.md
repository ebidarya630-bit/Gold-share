# GOLD DROP

A native Android proximity-sharing app prototype.

## Project foundation
- Native Android application using Kotlin and Jetpack Compose.
- Minimum SDK: Android 8.0 (API 26); target SDK: API 35 for the initial compatibility baseline.
- Runtime permissions are requested only when the related feature is used.
- No Accessibility Service, overlay, contacts, camera, microphone, or background location permission is requested by default.
- Nearby discovery and file transfer will be implemented as explicit, user-visible sessions.

## Planned connection methods
1. GOLD TOUCH: nearby-device discovery, then a user-approved connection and transfer session.
2. GOLD HAND: an explicitly started camera gesture session; no hidden or continuous camera use.

## Build
Open this repository in Android Studio (current stable), allow Gradle sync, then run the app on a physical Android device.

The initial app is a safe foundation only. Bluetooth discovery, gesture recognition, transfer protocol, and animated connection UI are added in later milestones.
