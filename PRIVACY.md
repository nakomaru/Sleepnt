# Privacy

Sleepn't doesn't collect, send or share anything. It has **no internet permission** (the build fails its own
checks if one ever appears), no analytics, no ads, no accounts and no crash reporting.

What stays on your phone, in the app's private storage:

* your alarms and their settings;
* copies of the music files you pick as alarm sounds;
* reference photos for the "photo match" mission;
* your wake-up history and your settings (including which missions and games you switched on or off).

Permissions, and why:

| Permission | Used for |
|---|---|
| Exact alarms, boot completed, wake lock, foreground service | Ringing on time, and re-arming alarms after a reboot |
| Notifications, full-screen intent | Showing the alarm over the lock screen |
| Vibrate, modify audio settings | Vibration, and keeping the alarm volume up |
| Camera | QR/barcode and photo-match missions (only when you add such a mission) |
| Microphone | The voice mission, on-device speech recognition |
| Physical activity | The step-count mission |

Speech recognition uses whatever recognizer your phone provides and asks for offline mode. If your phone's
recognizer sends audio to a server, that is your phone's recognizer, not this app.
