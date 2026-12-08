# Makerr API foundation

Dockerized API for a transparent, consent-based parental-control application.

## Included
- Health endpoint
- Parent account registration/login
- Short-lived one-time pairing codes
- Device list/unlink
- Explicit app-usage duration reporting
- PostgreSQL persistence

## Run on a Linux VPS
1. Install Docker Engine and the Compose plugin.
2. Copy `.env.example` to `.env`.
3. Replace both secrets with unique random values. Never commit `.env`.
4. Run `docker compose up -d --build`.
5. Put a TLS reverse proxy (Caddy or Nginx) in front of the API. Do not expose port 8000 directly to the public internet.
6. Verify `https://YOUR_DOMAIN/health`.

## API
- `GET /health`
- `POST /v1/auth/register`
- `POST /v1/auth/login`
- `POST /v1/pairing/code` (Bearer token)
- `POST /v1/pairing/claim` (visible child-device setup)
- `GET /v1/devices` (Bearer token)
- `POST /v1/devices/{id}/usage` (Bearer token)
- `GET /v1/devices/{id}/usage` (Bearer token)
- `DELETE /v1/devices/{id}` (Bearer token)

## Security status
This is a deployment foundation, not a production security audit. Before public launch add rate limiting, email verification, password reset, database migrations, audit logs, backup/restore tests, monitoring, and a TLS reverse proxy. Keep secrets outside Git.

The Android client must disclose monitoring clearly, request Android permissions in context, show an ongoing visible status where required, and provide an unlink/stop path. No covert camera/microphone capture, keylogging, private-message harvesting, or hidden surveillance is implemented.
