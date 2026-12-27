from datetime import datetime, timedelta, timezone
import secrets
import string

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel

app = FastAPI(title="Kaunos Remote API", version="0.1.0")

# Development-only CORS. Restrict this to your deployed web origin before release.
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["GET", "POST"],
    allow_headers=["*"],
)

CODE_TTL_SECONDS = 90
pairings: dict[str, dict] = {}


def now() -> datetime:
    return datetime.now(timezone.utc)


def new_code() -> str:
    alphabet = string.digits
    return "".join(secrets.choice(alphabet) for _ in range(6))


def get_active(code: str) -> dict:
    item = pairings.get(code)
    if not item or item["expires_at"] <= now() or item["claimed"]:
        pairings.pop(code, None)
        raise HTTPException(status_code=404, detail="Code expired or unavailable")
    return item


class CodeRequest(BaseModel):
    code: str


class DecisionRequest(BaseModel):
    code: str
    approved: bool


@app.get("/health")
def health():
    return {"ok": True, "service": "kaunos-remote"}


@app.post("/pairings")
def create_pairing():
    # Avoid collisions with currently active codes.
    for _ in range(20):
        code = new_code()
        if code not in pairings:
            break
    else:
        raise HTTPException(status_code=503, detail="Could not allocate a code")

    expires_at = now() + timedelta(seconds=CODE_TTL_SECONDS)
    pairings[code] = {
        "expires_at": expires_at,
        "claimed": False,
        "approved": None,
        "created_at": now(),
    }
    return {"code": code, "expires_in": CODE_TTL_SECONDS}


@app.post("/pairings/claim")
def claim_pairing(request: CodeRequest):
    item = get_active(request.code)
    item["claimed"] = True
    return {"claimed": True, "approval_required": True}


@app.post("/pairings/decision")
def decide_pairing(request: DecisionRequest):
    item = pairings.get(request.code)
    if not item or item["expires_at"] <= now() or not item["claimed"]:
        raise HTTPException(status_code=404, detail="Pairing request unavailable")
    item["approved"] = request.approved
    return {"approved": request.approved}


@app.get("/pairings/{code}")
def pairing_status(code: str):
    item = pairings.get(code)
    if not item or item["expires_at"] <= now():
        pairings.pop(code, None)
        raise HTTPException(status_code=404, detail="Code expired or unavailable")
    return {
        "claimed": item["claimed"],
        "approved": item["approved"],
        "expires_at": item["expires_at"].isoformat(),
    }
