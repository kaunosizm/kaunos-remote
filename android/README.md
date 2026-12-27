# Android companion app (starter)

The Android companion app is not implemented yet. The next Android Studio step is to create a Kotlin Android project and add the sample files under the matching package.

Required user-visible consent:
1. Ask the device owner to start a support session.
2. Show the pairing code and request explicit approval.
3. Use Android MediaProjection's system consent dialog before screen capture.
4. Keep a visible foreground-service notification while sharing.
5. Stop immediately when the owner ends the session or revokes permission.

Do not attempt to hide the app, bypass Android permissions, or enable accessibility access without the owner's manual action in Android Settings.
