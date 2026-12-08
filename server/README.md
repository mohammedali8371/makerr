# Makerr API foundation

Dockerized API for a transparent, consent-based parental-control application.

## Included
- Health endpoint
- One-tap child-device registration after an explicit consent screen
- Telegram notification to configured parent/admin chat IDs when a new device registers
- Parent account registration/login and legacy one-time pairing flow
- Device list/unlink
- Explicit app-usage duration reporting
- PostgreSQL persistence

## Run on a Linux VPS
1. Install Docker Engine and the Compose plugin.
2. Copy `.env.example` to `.env`.
3. Set strong random values for `POSTGRES_PASSWORD` and `JWT_SECRET`.
4. Set `TELEGRAM_BOT_TOKEN` to the bot token and `TELEGRAM_ADMIN_IDS` to a comma-separated list of parent/admin Telegram numeric IDs. Keep these values private and never commit `.env`.
5. Run `docker compose up -d --build`.
6. Put a TLS reverse proxy (Caddy or Nginx) in front of the API. Do not expose port 8000 directly to the public internet.
7. Verify `https://YOUR_DOMAIN/health`.

## Android build configuration
Set `MAKERR_API_BASE_URL` as a Gradle property or environment variable when building the APK. The Android app intentionally has no editable server field. If this value is empty, device registration will explain that the service has not been configured.

## API
- `GET /health`
- `POST /v1/device/register` (one-tap child setup; requires explicit consent in request)
- `POST /v1/auth/register`
- `POST /v1/auth/login`
- `POST /v1/pairing/code` (Bearer token)
- `POST /v1/pairing/claim` (legacy visible pairing flow)
- `GET /v1/devices` (Bearer token)
- `POST /v1/devices/{id}/usage` (Bearer token)
- `GET /v1/devices/{id}/usage` (Bearer token)
- `DELETE /v1/devices/{id}` (Bearer token)

## Device registration behavior
The child app creates a random installation identifier and sends it with the device model, Android version, and an explicit consent flag. The API stores a hash of that identifier and sends a Telegram notification to configured admin IDs. It does not collect contacts, messages, call logs, files, or location. Initial registration does not need camera or microphone permissions. Ask for those permissions only when a user intentionally starts a feature that needs them.

The Telegram notification requires both `TELEGRAM_BOT_TOKEN` and `TELEGRAM_ADMIN_IDS`. The API still records the device if Telegram is temporarily unavailable.

## Security status
This is a deployment foundation, not a production security audit. Before public launch add database migrations, durable rate limiting, audit logs, backup/restore tests, monitoring, and a TLS reverse proxy. The current registration endpoint has basic per-process rate limiting; it is not a substitute for production abuse protection.

No covert camera/microphone capture, keylogging, private-message harvesting, or hidden surveillance is implemented.
