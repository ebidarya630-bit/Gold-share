# GOLD SHARE

GOLD SHARE is an Android nearby-sharing app with two distinct handoff experiences:

- **GOLD DROP** — nearby device discovery and direct file transfer.
- **GOLD HAND** — gesture-triggered handoff: the sender presents a selected file with a fist, and the receiver opens a palm to release the transfer.

## GOLD DROP

1. On one phone, choose **Be discoverable**; on the other, choose **Find devices**.
2. Select the peer and compare the security digits shown on both phones.
3. Both users approve the connection.
4. Either connected phone can select one or multiple files to send.
5. The receiving phone sees progress, receives files into its private Received folder, and chooses where to save them.
6. Transfer history, cancellation, and session controls are available.

## GOLD HAND

GOLD HAND is available from the app and as an Android share target.

1. In Gallery, Photos, Files, a browser or another compatible app, select an item and choose **Share → GOLD HAND · GOLD SHARE**. You can also choose files inside GOLD HAND.
2. On the sender, tap **Prepare to send**. On the receiver, tap **Ready to receive**.
3. Compare the Nearby security digits and approve the connection on both phones.
4. The sender makes a fist in front of the active camera. The selected-file card animates backward and the sender signals readiness.
5. The receiver opens a palm in front of the active camera. GOLD HAND releases the selected files over the Nearby connection.
6. Received items appear in the in-app list with **Open**, **Save**, and **Share** actions.

The hand-recognition model is downloaded once on first use and cached privately on the device. An internet connection is needed for that first download; subsequent gesture recognition runs on-device. Camera use is limited to an explicitly active GOLD HAND session. The app does not read other apps' screens or keep the camera running in the background.

## Android transport and requirements

GOLD DROP and GOLD HAND use Google Play services Nearby Connections for peer discovery and peer-to-peer data transfer. Both phones need compatible Google Play services. Camera, Nearby, notification, and other Android permissions remain under the user's control.

## Interactive web preview

https://ebidarya630-bit.github.io/Gold-share/

The browser preview is a visual simulator only. It does not discover Android devices or transfer real files.

## Release validation

Neither mode should be considered production-ready until:
- The Android debug build succeeds on the current main commit.
- Two physical phones complete bidirectional connection and file-transfer tests.
- Images, videos, documents, multi-file batches, cancellation, duplicate filenames, large files, low-storage, and interrupted-transfer behavior are checked.
- GOLD HAND fist/open-palm recognition is tested in varied lighting, hand positions, and on supported devices, including Xiaomi HyperOS.
- First-run model download, offline relaunch, security, privacy, and cleanup behavior are reviewed.

GOLD HAND is a separate mode; its implementation does not change the GOLD DROP transport flow.
