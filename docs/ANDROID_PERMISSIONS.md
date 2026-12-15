# Android permissions and platform plan
GOLD DROP follows least-privilege permission design. Android permissions cannot be pre-granted by an app; users approve runtime permissions in Android system dialogs.

## Declared in the initial manifest
- BLE scan / advertise / connect: requested only when the user starts GOLD TOUCH.
- Legacy Bluetooth and fine location capped at API 30 for older Android versions.
- Camera: requested only when the user explicitly starts GOLD HAND.
- Notifications: requested only if/when user-visible foreground-session notifications are implemented.
- BLE and camera hardware are optional, so devices without them can still install the app.

## Deliberately not requested
- Accessibility Service: not needed for proximity sharing.
- Draw-over-other-apps / overlay: not needed for the planned full-screen connection experience.
- Background location: not needed; GOLD DROP must not track location.
- Microphone, contacts, SMS, call log, broad storage, and manage-all-files: not needed.
- Camera is never silently started in the background.

## Next implementation gates
1. Implement a permission rationale screen and request BLE permissions at GOLD TOUCH activation.
2. Implement BLE discovery with explicit start/stop and a visible user-controlled session.
3. Add a connected-device foreground service only when the actual persistent-session design requires it; comply with Android version foreground-service type and start restrictions.
4. Implement GOLD HAND as a camera session started while the app is visible. Android restricts starting camera foreground services from the background.
5. Use Android Photo Picker / Storage Access Framework for user-selected media; do not request broad media or storage permissions.
6. Evaluate Companion Device Manager / presence APIs for user-approved device association and background presence.
7. Add Wi-Fi Direct / nearby Wi-Fi permissions only when that transfer transport is implemented and its exact API requirements are confirmed.

## Compatibility baseline
- minSdk 26 (Android 8.0)
- compileSdk / targetSdk 35 for the first prototype baseline
- Java 17
- Kotlin + Jetpack Compose
Before Play Store release, update targetSdk to the then-current Play requirement and test on the full supported Android/OEM matrix.
