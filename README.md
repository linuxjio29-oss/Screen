# Android Screen Stream Lab

Visible, user-started Android screen sharing using MediaProjection and a local Python/Flask browser receiver.

## Settings
- 720p maximum long edge (1280 pixels)
- 5 FPS target (200 ms frame interval)
- JPEG quality 65
- Start/Stop controls
- Android MediaProjection consent dialog
- Ongoing foreground notification with Stop action
- Receiver keeps only the latest frame in memory; it does not record a video file

## Python receiver
From the `receiver` folder:
```bash
python -m pip install -r requirements.txt
python receiver.py
```
Open `http://127.0.0.1:5000` on the computer. Find its LAN address with `ipconfig` (Windows) or `ip addr` (Linux).

## Android app
Open this folder in Android Studio with JDK 17 and Android SDK 35.
Install/run the app. Enter `http://YOUR_COMPUTER_LAN_IP:5000` and the same lab token used in `receiver.py`. Default token: `change-this-test-token`.
Press START STREAMING and accept Android's capture prompt. Stop from the app or the ongoing notification.

Both devices must use the same trusted private Wi-Fi. Allow inbound TCP 5000 on the computer's private firewall if necessary. Do not port-forward or expose the receiver to the public internet. HTTP is enabled only to simplify this isolated LAN lab; use HTTPS outside it.

Android may block DRM or secure-window content. The actual frame rate depends on device load and network quality. Android 14+ requires fresh user consent for each new MediaProjection session.
