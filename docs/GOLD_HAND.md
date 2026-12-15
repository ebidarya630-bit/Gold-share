# GOLD HAND implementation notes

## User experience
- The Android Sharesheet exposes GOLD HAND for ACTION_SEND and ACTION_SEND_MULTIPLE with any file MIME type.
- In-app OpenMultipleDocuments selection supports images, videos, and documents.
- The sender advertises a dedicated Nearby service; the receiver discovers it.
- Both phones show Nearby authentication digits and require a local Accept action.
- The sender's recognized Closed_Fist gesture emits GH|READY and animates the file card backward.
- The receiver's recognized Open_Palm gesture, after readiness is received, emits GH|RELEASE.
- The sender then transmits each selected item as a Nearby file payload with name and MIME metadata.
- The receiver writes files into the app-private external GoldHandReceived directory and offers Open, Save, and Share.

## Gesture recognition
- MediaPipe Tasks Vision Gesture Recognizer runs in VIDEO mode with one hand.
- The official gesture_recognizer.task model is downloaded over HTTPS once and cached in app-private storage.
- CameraX analyzes 640x480 frames using a keep-latest strategy.
- A three-frame confidence streak and event cooldown reduce accidental triggers.
- The camera is bound only while the user has selected Send or Receive and the Activity is visible.

## Platform boundaries
- A normal Android app cannot silently inspect arbitrary content inside another app. Users must share the selected item to GOLD HAND or pick it through Android's document picker.
- Camera access is not kept alive after leaving the GOLD HAND session. Background camera use is restricted by Android.
- Both phones require compatible Google Play services for Nearby Connections.

## Validation still required
- CI build on the latest commit.
- Real two-phone pairing and transfer.
- Gesture accuracy across lighting, distance, hand orientation, and different cameras.
- Gallery share intents across common gallery apps.
- Video/document open handlers and FileProvider grants.
- Failure handling for partial/oversized files, model download errors, and low storage.
