# CallBypass

An Android app for a Pixel phone. You choose contacts, and when one of them calls,
the phone rings out loud at full volume, even if it is on **vibrate**, **silent**,
or **Do Not Disturb**. When the call is answered or ends, your volumes and DND go
back to how they were.

Built for a Pixel 10a on Android 16. Works on Android 12 and newer.

## How it works

1. A receiver hears every incoming call and reads the caller's number.
2. If the number matches a chosen contact, a foreground service starts.
3. If the phone is in normal ring mode and DND is off, it just raises the ring volume
   to the maximum and the phone rings as usual.
4. Otherwise it plays your ringtone itself on the **alarm** sound channel at full
   volume, with vibration. Vibrate, silent and DND do not mute alarms, so the ringer
   mode and DND are left alone.
   - If your DND settings block alarms, it allows them for the length of the call.
   - If a mode (such as Bedtime or a schedule) blocks alarms, the only way to ring is
     to turn that mode off. It stays off after the call, and a notification says so.
     Allow **Alarms** in the mode's settings to avoid this.
5. When you answer, decline, or the caller hangs up, it stops and puts every setting
   back. It never rings for more than 90 seconds. The notification has a **Silence**
   button.

Notes on the design:

- Android's call screening API is not called for numbers in your contacts, so the
  app uses the phone state broadcast plus the call log permission to get the number.
- DND is not switched to "Alarms only" and back, except in the mode case above. Android
  sets the ringer to silent in "Alarms only", and going from there back to normal DND
  leaves it silent after DND ends. It also turns a scheduled DND into a manual one.
- `targetSdk` is 34 on purpose. Apps that target Android 15 (API 35) or newer can no
  longer turn off a Do Not Disturb that the user switched on. Sideloaded apps do not
  need the Play Store's target level.

## Get the APK

Every push to GitHub builds the app in GitHub Actions.

1. Open the repo on GitHub, then **Actions** > the latest **Build APK** run.
2. Under **Artifacts**, download **CallBypass-apk** (a zip) and unzip it to get
   `app-release.apk`.

All builds are signed with the same key (`keystore/debug.keystore`, a throwaway key
for personal use), so a new build installs over the old one and keeps your contacts.

## Install on the Pixel

### Option A: straight on the phone (easiest)

1. Open the GitHub Actions page in Chrome on the phone (signed in to GitHub),
   download the artifact, and unzip it in the **Files** app. Or send the
   `app-release.apk` to the phone some other way (Google Drive, email to yourself).
2. Tap the APK. Android asks to allow installs from that app (Chrome, Files or
   Drive): tap **Settings**, turn on **Allow from this source**, go back, tap
   **Install**.
3. If Play Protect warns about an unknown app, tap **More details** > **Install
   anyway**.

### Option B: from a computer over USB

1. On the phone: **Settings > About phone**, tap **Build number** 7 times to turn on
   developer options.
2. **Settings > System > Developer options**, turn on **USB debugging**.
3. On the computer, install Android platform tools (`brew install android-platform-tools`
   on a Mac).
4. Plug in the phone, accept the "Allow USB debugging?" prompt, then run:

   ```sh
   adb install -r app-release.apk
   ```

## Set it up (one time)

Open **CallBypass** and tap **Allow** on each setup line until all four show ✅:

1. **Phone and call log access**: to see who is calling.
2. **Notifications**: shows the Silence button while ringing.
3. **Do Not Disturb access**: find CallBypass in the list and turn it on.
4. **Battery: Unrestricted**: so it still works when the app is closed.

If a setting is greyed out with "Restricted setting", open **Settings > Apps >
CallBypass**, tap the **⋮** menu at the top right, choose **Allow restricted
settings**, and try again.

Then tap **+ Add a contact** for each person, and **Test loud ring** to hear it.
Best real test: put the phone on vibrate and DND, and have one of them call you.

## Build it yourself

With Android Studio, open this folder and press Run. Or from a terminal with the
Android SDK installed: `./gradlew assembleRelease`.
