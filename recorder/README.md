# Call Recorder (sound test)

A bare test app, separate from CallBypass. It answers one question: on a Pixel 10a, is the
other person clear enough when a call is recorded through the microphone?

- Tap **Record** during a call. It stops on **Stop** or when the call ends.
- Each call is saved to **Recordings/Call Recordings** on the phone.
- It has no internet permission, and the build fails if one is ever added.

## How it works

Android mutes the microphone for ordinary apps during a call. An enabled accessibility
service that records with the `VOICE_RECOGNITION` source is exempt, so the recorder is one.
It requests no accessibility events and no window content, so it cannot see the screen.

What it records is the microphone, not the call itself. The other person is only what leaks
from the earpiece or speaker, and is nearly missing on a headset. A leveller raises the quiet
side by up to 30 dB.

## Credits

`GainProcessor.kt` and `M4aWriter.kt` come from
[Myna Call Recorder](https://github.com/joroizin/myna-call-recorder) (MIT, see
`THIRD_PARTY_LICENSE_myna.txt`), and the recording method follows its notes. The only change is
that `M4aWriter` writes to an open file instead of a path.

## Build

`./gradlew -p recorder assembleRelease` from the repository root, or take the APK from the
latest **Build Call Recorder APK** run under **Actions**.
