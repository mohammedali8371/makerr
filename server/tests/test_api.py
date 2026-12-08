import os

os.environ.setdefault("JWT_SECRET", "test-only-secret-that-is-long-enough-123456")
os.environ.setdefault("DATABASE_URL", "sqlite:///./makerr_test.db")

from fastapi.testclient import TestClient
from app.main import Base, SessionLocal, app, engine

client = TestClient(app)


def setup_function():
    Base.metadata.drop_all(bind=engine)
    Base.metadata.create_all(bind=engine)


def teardown_function():
    Base.metadata.drop_all(bind=engine)


def test_health():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["status"] == "ok"


def test_register_login_pair_and_usage():
    credentials = {"email": "parent@example.com", "password": "a-long-test-password"}
    registered = client.post("/v1/auth/register", json=credentials)
    assert registered.status_code == 200
    token = registered.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    duplicate = client.post("/v1/auth/register", json=credentials)
    assert duplicate.status_code == 409

    logged_in = client.post("/v1/auth/login", json=credentials)
    assert logged_in.status_code == 200

    code_response = client.post("/v1/pairing/code", headers=headers)
    assert code_response.status_code == 200
    code = code_response.json()["pairing_code"]

    paired = client.post("/v1/pairing/claim", json={
        "device_name": "Test Android",
        "platform": "android",
        "pairing_code": code,
    })
    assert paired.status_code == 200
    device_id = paired.json()["device_id"]

    reused = client.post("/v1/pairing/claim", json={
        "device_name": "Second attempt",
        "platform": "android",
        "pairing_code": code,
    })
    assert reused.status_code == 400

    usage = client.post(
        f"/v1/devices/{device_id}/usage",
        headers=headers,
        json={"app_package": "com.example.test", "foreground_seconds": 120},
    )
    assert usage.status_code == 200

    report = client.get(f"/v1/devices/{device_id}/usage", headers=headers)
    assert report.status_code == 200
    assert report.json()[0]["foreground_seconds"] == 120


def test_protected_routes_reject_missing_token():
    assert client.get("/v1/devices").status_code == 401


def test_one_tap_child_device_registration_requires_consent_and_is_idempotent():
    payload = {
        "installation_id": "a" * 64,
        "device_name": "Samsung Test",
        "model": "SM-Test",
        "android_version": "13",
        "consent": True,
    }
    rejected = client.post("/v1/device/register", json={**payload, "consent": False})
    assert rejected.status_code == 400

    first = client.post("/v1/device/register", json=payload)
    assert first.status_code == 200
    assert first.json()["status"] == "registered"
    assert first.json()["is_new"] is True

    second = client.post("/v1/device/register", json=payload)
    assert second.status_code == 200
    assert second.json()["is_new"] is False
    assert second.json()["device_id"] == first.json()["device_id"]
