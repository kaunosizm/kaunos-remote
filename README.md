# Kaunos Remote

Consent-first Android screen sharing from an Android phone to a browser.

## Current implementation
- Six-digit, one-time pairing code with a 90-second expiry.
- FastAPI WebSocket signaling relay for WebRTC offer/answer and ICE messages.
- Android companion app requests the Android system MediaProjection permission before capture.
- Screen sharing runs in a visible foreground service with a persistent notification and a stop action.
- Browser dashboard receives the Android screen through WebRTC.

**Remote touch, keyboard, and navigation control are not implemented yet.** This version is screen viewing only.

## Project layout
- `server/`: FastAPI pairing API and WebSocket signaling.
- `web/`: browser viewer.
- `app/`: Android Studio / Gradle application.
- `.github/workflows/android-apk.yml`: builds a debug APK on each push to main.

## Build the APK
Open the repository's **Actions** tab. Select the latest **Build Android APK** run. When it succeeds, download `kaunos-remote-debug-apk` from the run's Artifacts section.

## Run the server
```bash
cd server
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
uvicorn main:app --host 0.0.0.0 --port 8000
```

For a phone and PC on the same Wi-Fi, enter the PC's LAN address in both clients (for example `http://192.168.1.20:8000`). Allow the server port through the computer firewall. For use over the internet, deploy the API behind HTTPS/WSS and configure the web and Android clients to use that public address. The Android app's initial `10.0.2.2` value is for an Android emulator, not a physical phone.

## Connect
1. Start the server.
2. Open `web/index.html` in a browser and enter the server address.
3. Create a pairing code.
4. Enter the same address and code in the Android app.
5. Tap **Ekranımı paylaş** and approve Android's system screen-capture prompt.
6. Back in the browser, tap **Telefon ekranına bağlan**.

WebRTC uses a public STUN server. Some networks require a TURN relay for connectivity; a TURN service has not been configured yet.

## Security and production notes
- The phone owner must initiate sharing and approve Android's system capture prompt.
- A persistent notification remains visible and includes a stop action.
- No stealth capture, permission bypass, or hidden access is supported.
- This is an early development build. Pairing state is in memory, the API has no account authentication or rate limiting, and the WebSocket signaling endpoint needs stronger session authentication before public deployment.
- Use HTTPS/WSS for internet deployment. Do not expose the development server publicly as-is.
