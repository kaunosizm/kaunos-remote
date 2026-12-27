# Kaunos Remote

Kaunos Remote is a consent-first Android remote-support project.

## Project structure
- `server/`: FastAPI pairing and approval API.
- `web/`: minimal browser dashboard.
- `android/`: Android companion-app starter notes and Kotlin examples.

## Current status
This is an initial scaffold, not a working remote-control product yet. It currently supports short-lived pairing codes and an explicit approval state only. It does **not** stream the screen or send touch/keyboard input.

## Safety model
- The Android device owner must explicitly approve every session.
- Pairing codes expire after 90 seconds and are single-use.
- The Android app must use Android's visible, system-managed consent flows for screen capture.
- Any future accessibility-based interaction must be explicitly enabled by the device owner in Android Settings.
- No hidden access, permission bypass, or stealth operation is supported.

## Run the API locally
```bash
cd server
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
uvicorn main:app --reload
```

Open `web/index.html` in a browser. The page defaults to `http://127.0.0.1:8000`.

The in-memory pairing store is for development only. Before deployment, add authenticated accounts, persistent storage, HTTPS, rate limiting, audit logs, and secure session tokens.
