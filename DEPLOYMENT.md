# NEON ESCAPE — Deployment Guide

> **Verification status:** prepared and configuration-checked; **not** deployed
> to a live production environment. The Docker files below are provided as a
> starting point — validate them in your own environment before relying on
> them (`docker compose -f docker-compose.prod.yml config`).

## Architecture in production

One Spring Boot jar serves both the API and the static game frontend
(same origin, so the HttpOnly auth cookie works without CORS). MySQL 8.4
holds players and scores. Put a reverse proxy (Caddy or nginx) in front for
HTTPS.

```
Browser ──HTTPS──> Caddy/nginx ──HTTP──> Spring Boot jar (:8080) ──> MySQL 8.4
```

## 1. Production environment variables

Copy `.env.production.example` to `.env` on the server and fill in real
values. **Never commit `.env` or real secrets.**

| Variable | Purpose |
|---|---|
| `DB_URL` | JDBC URL, e.g. `jdbc:mysql://db-host:3306/neon_escape?useSSL=true&serverTimezone=UTC` |
| `DB_USERNAME` / `DB_PASSWORD` | Dedicated least-privilege MySQL user |
| `JWT_SECRET` | Long random secret (≥ 32 chars): `openssl rand -base64 48` |
| `JWT_EXPIRATION_MINUTES` | Token lifetime (default 10080 = 7 days) |
| `COOKIE_SECURE` | **`true`** in production (HTTPS only) |
| `CORS_ALLOWED_ORIGINS` | Only needed if the frontend is served from another origin |
| `PORT` | Backend port (default 8080) |

## 2. MySQL production setup

```sql
CREATE DATABASE neon_escape CHARACTER SET utf8mb4;
CREATE USER 'neon_app'@'%' IDENTIFIED BY '<strong-generated-password>';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX
  ON neon_escape.* TO 'neon_app'@'%';
```

Restrict network access to the app server only (firewall / private network /
`bind-address`), enable TLS (`useSSL=true` in `DB_URL`), and schedule
backups (`mysqldump` or managed snapshots). Tables are created by Hibernate
(`ddl-auto: update`) on first start; for larger systems switch to
Flyway/Liquibase migrations.

## 3. Option A — Docker Compose (app + MySQL)

```bash
cp .env.production.example .env   # then edit with real secrets
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml ps
curl http://localhost:8080/api/health
```

The `Dockerfile` builds the jar in a Maven/JDK 21 stage and runs it on a
JRE 21 image as a non-root user, with `frontend/` copied alongside so the
same-origin serving works.

## 4. Option B — Jar on a VPS

```bash
cd backend && ./mvnw -DskipTests package
# copy target/neon-escape-backend-1.0.0.jar and ../frontend to the server, then:
export DB_URL=... DB_USERNAME=... DB_PASSWORD=... JWT_SECRET=... COOKIE_SECURE=true
java -jar neon-escape-backend-1.0.0.jar
```

Run it under systemd (or your process manager) with the environment variables
in a root-only `EnvironmentFile`, and keep `frontend/` next to the working
directory as in the repo layout (the backend serves `file:../frontend/`
relative to `backend/`; if you run the jar elsewhere, keep the same
relative layout or serve the frontend separately and set CORS origins).

## 5. HTTPS reverse proxy

Caddy (automatic certificates) — `Caddyfile`:

```
game.example.com {
    reverse_proxy localhost:8080
}
```

nginx equivalent: terminate TLS with your certificate, then
`proxy_pass http://127.0.0.1:8080;` with `proxy_set_header Host $host;`
and `X-Forwarded-Proto`. With HTTPS in place, `COOKIE_SECURE=true` ensures
the JWT cookie is only sent over TLS; `SameSite=Lax` and CSRF double-submit
protection remain active.

## 6. Frontend deployment

Default (recommended): served by the backend itself — nothing extra to
deploy. Alternative: host `frontend/` on any static host, set
`apiBaseUrl` in `frontend/js/config.js` to your API origin, and add that
origin to `CORS_ALLOWED_ORIGINS` (credentials are allowed for listed
origins only).

## 7. Post-deploy checklist

- `GET /api/health` returns `{"status":"UP","database":"UP",...}`
- Register, log out, log in, submit a score, check the leaderboard
- Confirm the JWT cookie shows `Secure; HttpOnly; SameSite=Lax` in dev tools
- Confirm no dev-default passwords/secrets are in use anywhere
- Backups scheduled; logs monitored; MySQL not publicly reachable

## 8. Docker deployment (exact commands)

```bash
cp .env.production.example .env   # edit: real DB/JWT secrets, DOMAIN, CORS origin
docker compose -f docker-compose.prod.yml config        # validate rendering
docker compose -f docker-compose.prod.yml up -d --build # app + MySQL 8.4
docker compose -f docker-compose.prod.yml ps            # both healthy
curl http://127.0.0.1:8080/api/health                   # {"status":"UP",...}
./scripts/verify-deployment.sh http://127.0.0.1:8080    # full API flow check
docker compose -f docker-compose.prod.yml logs -f app   # logs
docker compose -f docker-compose.prod.yml restart       # persistence check:
./scripts/verify-deployment.sh http://127.0.0.1:8080    # data survives (named volume)
docker compose -f docker-compose.prod.yml down          # stop, data kept
# docker compose -f docker-compose.prod.yml down -v     # stop AND delete data
```

With a domain pointing at the server, add automatic HTTPS via Caddy:

```bash
docker compose -f docker-compose.prod.yml --profile https up -d --build
./scripts/verify-deployment.sh https://game.example.com
```

Notes: the app port binds to `127.0.0.1` only (public traffic via Caddy);
MySQL publishes no host port; both services have healthchecks and
`restart: unless-stopped`; MySQL data persists in the
`neon-escape-mysql-data` volume. Backups: `./scripts/backup.sh`
(cron example inside the script).

> **Verification status (19 Dec 2026):** Dockerfile passes hadolint;
> `docker compose config` renders cleanly (Compose v2.32.4); the app
> healthcheck command and `scripts/verify-deployment.sh` were executed
> successfully against the app running locally with MySQL 8.4.6.
> Containers themselves could **not** be built/run in the development
> sandbox (no container runtime privileges: rootful `setns: operation
> not permitted`, rootless blocked by AppArmor user-namespace
> restriction, registry pulls blocked for the daemon). Run the commands
> above on your machine/server for the first true container test.

## 9. Recommended hosting (student portfolio)

Compared Dec 2026 (list prices, check before buying):

| Option | Spec | Approx. cost | Notes |
|---|---|---|---|
| **DigitalOcean Droplet (recommended)** | 1 vCPU / 2 GiB / 50 GiB | **$12/mo** (+20% weekly backups = $14.40) | Simple VPS, Docker + Compose as-is, persistent disk, Caddy HTTPS |
| AWS Lightsail | 2 vCPU / 2 GiB / 60 GiB | $12/mo | Similar bundle; AWS account/billing complexity |
| AWS EC2 t3.small | 2 vCPU / 2 GiB + EBS + IPv4 | ~$22-24/mo | Most flexible, most complexity and bill surprises |
| Render | 1 CPU / 2 GiB web service $25/mo + MySQL self-managed on persistent disk ($0.25/GB-mo) | ~$32+/mo | No managed MySQL; two services to run; easiest deploys, priciest here |

Recommendation: one DigitalOcean Basic Droplet (2 GiB) running this
Compose stack with the Caddy HTTPS profile. MySQL stays in its volume on
the same droplet; enable weekly backups and/or `scripts/backup.sh`.

### Exact steps only you can do (account/payment/DNS)

1. Create a DigitalOcean account and add a payment method.
2. Create a Droplet: Ubuntu 24.04, Basic Regular, 2 GiB ($12/mo), region
   near your users, add your SSH key. Enable weekly backups if desired.
3. Buy/own a domain and create an A record (e.g. `game`) pointing to the
   droplet's public IPv4.
4. SSH in, install Docker Engine + Compose plugin (Docker's official
   Ubuntu instructions), clone/copy this project.
5. `cp .env.production.example .env`, set real secrets
   (`openssl rand -base64 48` for `JWT_SECRET`, strong DB passwords),
   `DOMAIN=game.yourdomain`, `CORS_ALLOWED_ORIGINS=https://game.yourdomain`.
6. `docker compose -f docker-compose.prod.yml --profile https up -d --build`
7. `./scripts/verify-deployment.sh https://game.yourdomain` and open the
   URL in a browser; play a level and confirm the leaderboard updates.
8. Schedule `./scripts/backup.sh` in cron.

**Public URL:** not yet deployed - no live URL exists until the steps
above are completed. Do not share a URL until step 7 passes.
