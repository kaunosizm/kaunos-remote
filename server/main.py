from datetime import datetime, timedelta, timezone
import asyncio
import secrets
import string

from fastapi import FastAPI, HTTPException, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

app = FastAPI(title="Kaunos Remote API", version="0.2.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # Restrict to your web app origin before public deployment.
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)

CODE_TTL_SECONDS = 90
pairings: dict[str, dict] = {}
socket_lock = asyncio.Lock()
sockets: dict[str, dict[str, WebSocket]] = {}


def now() -> datetime:
    return datetime.now(timezone.utc)


def new_code() -> str:
    return "".join(secrets.choice(string.digits) for _ in range(6))


def get_pairing(code: str) -> dict:
    item = pairings.get(code)
    if not item or item["expires_at"] <= now():
        pairings.pop(code, None)
        raise HTTPException(status_code=404, detail="Code expired or unavailable")
    return item


class CodeRequest(BaseModel):
    code: str


@app.get("/health")
def health():
    return {"ok": True, "service": "kaunos-remote"}


@app.post("/pairings")
def create_pairing():
    for _ in range(30):
        code = new_code()
        if code not in pairings:
            break
    else:
        raise HTTPException(status_code=503, detail="Could not allocate a code")

    pairings[code] = {
        "expires_at": now() + timedelta(seconds=CODE_TTL_SECONDS),
        "claimed": False,
        "created_at": now(),
    }
    return {"code": code, "expires_in": CODE_TTL_SECONDS}


@app.post("/pairings/claim")
def claim_pairing(request: CodeRequest):
    item = get_pairing(request.code)
    if item["claimed"]:
        raise HTTPException(status_code=409, detail="Code already used")
    item["claimed"] = True
    return {"claimed": True, "approval_required": True}


@app.get("/pairings/{code}")
def pairing_status(code: str):
    item = get_pairing(code)
    return {
        "claimed": item["claimed"],
        "expires_at": item["expires_at"].isoformat(),
    }


@app.websocket("/ws/{code}/{role}")
async def signaling_socket(websocket: WebSocket, code: str, role: str):
    if role not in {"web", "android"}:
        await websocket.close(code=1008)
        return
    item = pairings.get(code)
    if not item or item["expires_at"] <= now() or not item["claimed"]:
        await websocket.close(code=1008)
        return

    await websocket.accept()
    async with socket_lock:
        room = sockets.setdefault(code, {})
        old = room.get(role)
        room[role] = websocket
    if old and old is not websocket:
        try:
            await old.close(code=4001)
        except Exception:
            pass

    try:
        while True:
            message = await websocket.receive_text()
            # Only relay WebRTC signaling messages; no remote-control commands.
            if len(message) > 64_000:
                await websocket.close(code=1009)
                break
            async with socket_lock:
                other = sockets.get(code, {}).get("android" if role == "web" else "web")
            if other:
                try:
                    await other.send_text(message)
                except Exception:
                    pass
    except WebSocketDisconnect:
        pass
    finally:
        async with socket_lock:
            room = sockets.get(code, {})
            if room.get(role) is websocket:
                room.pop(role, None)
            if not room:
                sockets.pop(code, None)
