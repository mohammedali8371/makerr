import hashlib
import hmac
import html
import os
import secrets
import time
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone
from typing import Optional

from fastapi import Depends, FastAPI, HTTPException, Header, Request
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field
from sqlalchemy import create_engine, Boolean, DateTime, ForeignKey, Integer, String, select
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, sessionmaker, Session

DATABASE_URL = os.getenv("DATABASE_URL", "sqlite:///./makerr.db")
JWT_SECRET = os.getenv("JWT_SECRET", "")
TOKEN_TTL_HOURS = int(os.getenv("TOKEN_TTL_HOURS", "24"))
if not JWT_SECRET or len(JWT_SECRET) < 32:
    raise RuntimeError("Set JWT_SECRET to a random secret of at least 32 characters")

connect_args = {"check_same_thread": False} if DATABASE_URL.startswith("sqlite") else {}
engine = create_engine(DATABASE_URL, connect_args=connect_args, pool_pre_ping=True)
SessionLocal = sessionmaker(bind=engine, autoflush=False, autocommit=False)

class Base(DeclarativeBase):
    pass

class User(Base):
    __tablename__ = "users"
    id: Mapped[int] = mapped_column(primary_key=True)
    email: Mapped[str] = mapped_column(String(255), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(256))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

class Device(Base):
    __tablename__ = "devices"
    id: Mapped[int] = mapped_column(primary_key=True)
    owner_id: Mapped[int] = mapped_column(ForeignKey("users.id"), index=True)
    device_name: Mapped[str] = mapped_column(String(100))
    platform: Mapped[str] = mapped_column(String(30), default="android")
    paired_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))
    last_seen: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    active: Mapped[bool] = mapped_column(Boolean, default=True)

class PairCode(Base):
    __tablename__ = "pair_codes"
    id: Mapped[int] = mapped_column(primary_key=True)
    owner_id: Mapped[int] = mapped_column(ForeignKey("users.id"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    used: Mapped[bool] = mapped_column(Boolean, default=False)

class ChildDevice(Base):
    __tablename__ = "child_devices"
    id: Mapped[int] = mapped_column(primary_key=True)
    install_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True)
    device_name: Mapped[str] = mapped_column(String(100))
    model: Mapped[str] = mapped_column(String(100))
    android_version: Mapped[str] = mapped_column(String(30))
    consented_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    registered_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))
    last_seen: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

class UsageEvent(Base):
    __tablename__ = "usage_events"
    id: Mapped[int] = mapped_column(primary_key=True)
    device_id: Mapped[int] = mapped_column(ForeignKey("devices.id"), index=True)
    app_package: Mapped[str] = mapped_column(String(255))
    foreground_seconds: Mapped[int] = mapped_column(Integer)
    recorded_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

Base.metadata.create_all(engine)
app = FastAPI(title="Makerr Parental Control API", version="0.2.0")
allowed_origins = [x.strip() for x in os.getenv("CORS_ORIGINS", "").split(",") if x.strip()]
app.add_middleware(CORSMiddleware, allow_origins=allowed_origins, allow_credentials=False, allow_methods=["GET","POST","DELETE"], allow_headers=["Authorization","Content-Type"])

def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()

def hash_password(password: str) -> str:
    salt = secrets.token_bytes(16)
    digest = hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 310000)
    return salt.hex() + ":" + digest.hex()

def verify_password(password: str, stored: str) -> bool:
    try:
        salt_hex, digest_hex = stored.split(":")
        actual = hashlib.pbkdf2_hmac("sha256", password.encode(), bytes.fromhex(salt_hex), 310000).hex()
        return hmac.compare_digest(actual, digest_hex)
    except Exception:
        return False

def make_token(user_id: int) -> str:
    import base64, json
    payload = base64.urlsafe_b64encode(json.dumps({"sub": user_id, "exp": int(time.time()) + TOKEN_TTL_HOURS*3600}).encode()).decode().rstrip("=")
    sig = hmac.new(JWT_SECRET.encode(), payload.encode(), hashlib.sha256).hexdigest()
    return payload + "." + sig

def read_token(token: str) -> int:
    import base64, json
    try:
        payload, sig = token.split(".")
        expected = hmac.new(JWT_SECRET.encode(), payload.encode(), hashlib.sha256).hexdigest()
        if not hmac.compare_digest(sig, expected):
            raise ValueError()
        data = json.loads(base64.urlsafe_b64decode(payload + "=" * (-len(payload) % 4)))
        if int(data["exp"]) < int(time.time()):
            raise ValueError()
        return int(data["sub"])
    except Exception:
        raise HTTPException(status_code=401, detail="Invalid or expired token")

def current_user(authorization: str = Header(default="")) -> int:
    if not authorization.startswith("Bearer "):
        raise HTTPException(status_code=401, detail="Bearer token required")
    return read_token(authorization[7:])

class RegisterIn(BaseModel):
    email: str = Field(min_length=5, max_length=255)
    password: str = Field(min_length=12, max_length=128)

class LoginIn(BaseModel):
    email: str
    password: str

class PairIn(BaseModel):
    device_name: str = Field(min_length=1, max_length=100)
    platform: str = Field(default="android", max_length=30)
    pairing_code: str = Field(min_length=20, max_length=128)

class DeviceRegistrationIn(BaseModel):
    installation_id: str = Field(min_length=32, max_length=64, pattern=r"^[a-fA-F0-9-]+$")
    device_name: str = Field(min_length=1, max_length=100)
    model: str = Field(min_length=1, max_length=100)
    android_version: str = Field(min_length=1, max_length=30)
    consent: bool

class UsageIn(BaseModel):
    app_package: str = Field(min_length=1, max_length=255)
    foreground_seconds: int = Field(ge=0, le=86400)

_registration_attempts = {}
def notify_telegram_device(device: ChildDevice):
    token = os.getenv("TELEGRAM_BOT_TOKEN", "").strip()
    admin_ids = [x.strip() for x in os.getenv("TELEGRAM_ADMIN_IDS", "").split(",") if x.strip()]
    if not token or not admin_ids:
        return
    message = (
        "📱 <b>تم تسجيل جهاز جديد في Maker</b>\n\n"
        f"الاسم: <b>{html.escape(device.device_name)}</b>\n"
        f"الطراز: {html.escape(device.model)}\n"
        f"إصدار Android: {html.escape(device.android_version)}\n"
        f"وقت التسجيل: {device.registered_at.strftime('%Y-%m-%d %H:%M UTC')}\n"
        "تم التسجيل بعد موافقة مستخدم الجهاز داخل التطبيق."
    )
    for admin_id in admin_ids:
        try:
            payload = urllib.parse.urlencode({"chat_id": admin_id, "text": message, "parse_mode": "HTML"}).encode()
            req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage", data=payload, method="POST")
            with urllib.request.urlopen(req, timeout=4):
                pass
        except Exception:
            # Device registration must not fail just because Telegram is temporarily unavailable.
            pass

@app.get("/health")
def health():
    return {"status": "ok", "service": "makerr-api", "version": "0.2.0"}

@app.post("/v1/device/register")
def register_child_device(data: DeviceRegistrationIn, request: Request, db: Session = Depends(get_db)):
    if not data.consent:
        raise HTTPException(status_code=400, detail="Device owner consent is required")
    client_ip = request.client.host if request.client else "unknown"
    now = time.time()
    attempts = [stamp for stamp in _registration_attempts.get(client_ip, []) if now - stamp < 600]
    if len(attempts) >= 5:
        raise HTTPException(status_code=429, detail="Too many registration attempts. Try again later.")
    attempts.append(now)
    _registration_attempts[client_ip] = attempts

    install_hash = hashlib.sha256(data.installation_id.encode()).hexdigest()
    device = db.scalar(select(ChildDevice).where(ChildDevice.install_hash == install_hash))
    is_new = device is None
    if is_new:
        device = ChildDevice(
            install_hash=install_hash,
            device_name=data.device_name.strip(),
            model=data.model.strip(),
            android_version=data.android_version.strip(),
            consented_at=datetime.now(timezone.utc),
            registered_at=datetime.now(timezone.utc),
            last_seen=datetime.now(timezone.utc),
        )
        db.add(device)
    else:
        device.device_name = data.device_name.strip()
        device.model = data.model.strip()
        device.android_version = data.android_version.strip()
        device.last_seen = datetime.now(timezone.utc)
    db.commit()
    db.refresh(device)
    if is_new:
        notify_telegram_device(device)
    return {"status": "registered", "device_id": device.id, "is_new": is_new}

@app.post("/v1/auth/register")
def register(data: RegisterIn, db: Session = Depends(get_db)):
    email = data.email.strip().lower()
    if db.scalar(select(User).where(User.email == email)):
        raise HTTPException(status_code=409, detail="Email already registered")
    user = User(email=email, password_hash=hash_password(data.password))
    db.add(user); db.commit(); db.refresh(user)
    return {"access_token": make_token(user.id), "token_type": "bearer"}

@app.post("/v1/auth/login")
def login(data: LoginIn, db: Session = Depends(get_db)):
    user = db.scalar(select(User).where(User.email == data.email.strip().lower()))
    if not user or not verify_password(data.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Incorrect email or password")
    return {"access_token": make_token(user.id), "token_type": "bearer"}

@app.post("/v1/pairing/code")
def create_pairing_code(user_id: int = Depends(current_user), db: Session = Depends(get_db)):
    raw = secrets.token_urlsafe(32)
    row = PairCode(owner_id=user_id, token_hash=hashlib.sha256(raw.encode()).hexdigest(),
                   expires_at=datetime.now(timezone.utc) + timedelta(minutes=10))
    db.add(row); db.commit()
    return {"pairing_code": raw, "expires_in_seconds": 600, "notice": "Share only with the child device during visible, consent-based setup."}

@app.post("/v1/pairing/claim")
def claim_device(data: PairIn, db: Session = Depends(get_db)):
    digest = hashlib.sha256(data.pairing_code.encode()).hexdigest()
    code = db.scalar(select(PairCode).where(PairCode.token_hash == digest))
    now = datetime.now(timezone.utc)
    if not code or code.used or code.expires_at.replace(tzinfo=timezone.utc) < now:
        raise HTTPException(status_code=400, detail="Pairing code is invalid, expired, or already used")
    code.used = True
    device = Device(owner_id=code.owner_id, device_name=data.device_name, platform=data.platform)
    db.add(device); db.commit(); db.refresh(device)
    return {"device_id": device.id, "status": "paired", "notice": "Pairing must be initiated visibly on the device."}

@app.get("/v1/devices")
def list_devices(user_id: int = Depends(current_user), db: Session = Depends(get_db)):
    rows = db.scalars(select(Device).where(Device.owner_id == user_id, Device.active == True)).all()
    return [{"id": d.id, "name": d.device_name, "platform": d.platform, "last_seen": d.last_seen, "paired_at": d.paired_at} for d in rows]

@app.post("/v1/devices/{device_id}/usage")
def add_usage(device_id: int, data: UsageIn, user_id: int = Depends(current_user), db: Session = Depends(get_db)):
    device = db.scalar(select(Device).where(Device.id == device_id, Device.owner_id == user_id, Device.active == True))
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    event = UsageEvent(device_id=device_id, app_package=data.app_package, foreground_seconds=data.foreground_seconds)
    device.last_seen = datetime.now(timezone.utc)
    db.add(event); db.commit()
    return {"status": "recorded"}

@app.get("/v1/devices/{device_id}/usage")
def get_usage(device_id: int, user_id: int = Depends(current_user), db: Session = Depends(get_db)):
    device = db.scalar(select(Device).where(Device.id == device_id, Device.owner_id == user_id))
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    rows = db.scalars(select(UsageEvent).where(UsageEvent.device_id == device_id).order_by(UsageEvent.recorded_at.desc()).limit(500)).all()
    return [{"app_package": e.app_package, "foreground_seconds": e.foreground_seconds, "recorded_at": e.recorded_at} for e in rows]

@app.delete("/v1/devices/{device_id}")
def unlink_device(device_id: int, user_id: int = Depends(current_user), db: Session = Depends(get_db)):
    device = db.scalar(select(Device).where(Device.id == device_id, Device.owner_id == user_id))
    if not device:
        raise HTTPException(status_code=404, detail="Device not found")
    device.active = False
    db.commit()
    return {"status": "unlinked"}
