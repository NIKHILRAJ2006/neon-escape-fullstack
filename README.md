# NEON ESCAPE — Full-Stack Edition

A cyberpunk survival platformer that runs in the browser, upgraded into a
simple full-stack project: the original HTML/CSS/JavaScript/Canvas game is
preserved exactly as it was, and a **Java Spring Boot + MySQL** backend adds
player accounts, automatic score submission and a global leaderboard.

> The game is fully playable without the backend. If the server is
> unavailable, progress still saves in the browser (LocalStorage) and the
> game shows a clear “online score submission failed” notice.

---

## Features

**The game (unchanged from the original)**

- 5 sectors: Digital Awakening, Neon Maze, Firewall Attack, Data Collapse,
  Final Escape — each with its own mechanics
- Keyboard controls (WASD/arrows, double-jump, dash, pause, restart) and
  mobile multi-touch controls
- Energy crystals, sentinels/drones, spikes, lasers, moving and crumbling
  platforms, switch-and-gate puzzles, key shards, checkpoints
- Health/energy HUD, countdown timer, score and bonuses, 3 difficulties
- Achievements, player statistics, settings, synthwave music + sound effects
- LocalStorage save for high scores, progress, achievements and settings

**Online features (new)**

- Player registration and login with BCrypt-hashed passwords
- JWT authentication stored in a secure **HttpOnly cookie**
  (`SameSite=Lax`, `Secure` configurable for HTTPS) — never in LocalStorage
- CSRF protection via the double-submit token pattern, layered on SameSite
- Automatic score submission when a sector is cleared, the game is won, or
  a run ends (game over)
- Player profile: online best score, highest sector, recent submissions
- Global leaderboard (top 10 by default, paginated) with deterministic
  tie-breaking; never exposes email addresses or other private data
- Loading states, API/network error handling, offline-friendly behaviour

## Technology stack

| Layer    | Technology |
|----------|------------|
| Frontend | HTML5, CSS3, Vanilla JavaScript, Canvas API (no framework) |
| Backend  | Java 21, Spring Boot 3.4, Spring Security, Spring Data JPA / Hibernate, Maven, REST, JWT (JJWT) |
| Database | MySQL 8 (H2 only for tests and the optional `dev` profile) |

## Project structure

```
neon-escape-fullstack/
├── frontend/                  # The original game + online integration
│   ├── index.html             # Original game (7 added lines: 1 CSS link,
│   │                          #   2 score-event hooks, 2 script tags)
│   ├── css/online.css         # Login / profile / leaderboard styling (same neon theme)
│   └── js/
│       ├── config.js          # API base URL configuration
│       └── online.js          # Accounts, score submission, leaderboard UI
├── backend/                   # Spring Boot application (Maven)
│   ├── pom.xml
│   ├── mvnw / mvnw.cmd        # Maven wrapper
│   └── src/
│       ├── main/java/com/neonescape/
│       │   ├── controller/    # REST endpoints
│       │   ├── service/       # Business logic
│       │   ├── repository/    # Spring Data JPA repositories
│       │   ├── entity/        # Player, GameScore
│       │   ├── dto/           # Request/response objects + validation
│       │   ├── config/        # Security, CORS, typed properties
│       │   ├── security/      # JWT service + filters, CSRF cookie filter
│       │   └── exception/     # ApiException + global error handler
│       ├── main/resources/    # application.yml (+ dev profile)
│       └── test/              # Integration tests (H2 test profile)
├── docker-compose.yml         # Local MySQL for development
├── .env.example               # Documented environment variables
└── README.md
```

### How the integration works (without touching the game)

The original game code is byte-for-byte identical except for **7 added
lines** in `frontend/index.html`: a stylesheet link, two script tags, and
two one-line hooks where the game already ends a run (`gameOver()` and
`completeLevel()`) that dispatch a `neon:game-ended` browser event carrying
the score, highest sector completed and crystals collected.
`frontend/js/online.js` listens for that event and talks to the backend.
Menus, levels, controls, animations and the LocalStorage save are untouched.

---

## Running the complete project

### Prerequisites

- Java 21+ (`java -version`)
- MySQL 8 — or Docker, to use the included `docker-compose.yml`

### 1. Start MySQL

With Docker (easiest):

```bash
docker compose up -d
```

This starts MySQL on `localhost:3306` with database `neon_escape` and the
local-development credentials from `.env.example`
(user `neon`, password `neon_dev_password`).

Or use your own MySQL and create the database/user yourself:

```sql
CREATE DATABASE neon_escape;
CREATE USER 'neon'@'localhost' IDENTIFIED BY 'neon_dev_password';
GRANT ALL PRIVILEGES ON neon_escape.* TO 'neon'@'localhost';
```

### 2. Configure the backend

All configuration comes from environment variables (see `.env.example`).
For local development the defaults in `application.yml` already match the
docker-compose MySQL, so this step is optional locally — but **always set
real values in production**, especially `JWT_SECRET`:

```bash
export DB_URL="jdbc:mysql://localhost:3306/neon_escape?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
export DB_USERNAME="neon"
export DB_PASSWORD="neon_dev_password"
export JWT_SECRET="$(openssl rand -base64 48)"
# export COOKIE_SECURE=true        # when served over HTTPS
# export CORS_ALLOWED_ORIGINS="https://your-frontend.example.com"
```

### 3. Run the backend (it also serves the game)

```bash
cd backend
./mvnw spring-boot:run
```

Then open **http://localhost:8080** — the backend serves the `frontend/`
folder from the same origin as the API, so the auth cookie just works with
no CORS configuration. Tables are created automatically on first start
(Hibernate `ddl-auto: update`).

> **No MySQL handy?** `./mvnw spring-boot:run -Dspring-boot.run.profiles=dev`
> runs against an in-memory H2 database instead. Data is lost on restart;
> use MySQL for anything real.

### 4. (Alternative) Serve the frontend separately

If you prefer a static dev server for the frontend:

```bash
cd frontend
python3 -m http.server 5500
```

Then set `apiBaseUrl: 'http://localhost:8080'` in `frontend/js/config.js`
and make sure `http://localhost:5500` is in the backend's
`CORS_ALLOWED_ORIGINS` (it is, by default). Open http://localhost:5500.
Cookies still work because the backend allows credentials for that origin.

### Building a deployable jar

```bash
cd backend
./mvnw -DskipTests package
java -jar target/neon-escape-backend-1.0.0.jar   # with env vars set as above
```

---

## API documentation

Base URL: `http://localhost:8080`. All bodies are JSON. Authentication is
the HttpOnly `neon_escape_token` cookie set by register/login; browsers
send it automatically. State-changing requests (POST) must also echo the
`XSRF-TOKEN` cookie value in an `X-XSRF-TOKEN` header (CSRF protection) —
the frontend does this for you; the curl examples below show how.

Errors always have the shape:

```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Please fix the highlighted fields and try again.",
  "fieldErrors": { "password": "Password must be 8-72 characters" },
  "timestamp": "2026-12-19T13:30:00Z"
}
```

### Auth

#### `POST /api/auth/register` — create account (201, sets auth cookie)

```bash
# 1) get a CSRF cookie, 2) register with it
curl -s -c cookies.txt http://localhost:8080/api/leaderboard > /dev/null
XSRF=$(grep XSRF-TOKEN cookies.txt | awk '{print $7}')
curl -s -b cookies.txt -c cookies.txt -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" -H "X-XSRF-TOKEN: $XSRF" \
  -d '{"username":"neon_runner","email":"runner@example.com","password":"password123"}'
```

```json
{ "id": 1, "username": "neon_runner", "email": "runner@example.com",
  "createdAt": "2026-12-19T13:30:00Z" }
```

Validation: username 3–30 chars (letters/numbers/underscore), valid email,
password 8–72 chars. Duplicate username or email → `409 Conflict`.

#### `POST /api/auth/login` — log in (200, sets auth cookie)

```json
{ "username": "neon_runner", "password": "password123" }
```

Bad username or password → `401` with a generic
`"Invalid username or password."` message.

#### `GET /api/auth/me` — current player (200 / 401 if not logged in)

Returns the same player object as register/login.

#### `POST /api/auth/logout` — log out (204, expires the auth cookie)

### Scores (login required)

#### `POST /api/scores` — submit a result (201)

```json
{ "score": 4200, "highestLevelCompleted": 4, "crystalsCollected": 11 }
```

The score is attached to the player from the JWT — a player id in the body
would be ignored. Server-side validation: score 0–200,000,
`highestLevelCompleted` 1–5, crystals 0–200 (sanity caps; see limitations).

#### `GET /api/scores/my` — my score history, newest first

```json
[ { "id": 3, "score": 4200, "highestLevelCompleted": 4,
    "crystalsCollected": 11, "completedAt": "2026-12-19T13:35:00Z" } ]
```

#### `GET /api/scores/my/best` — my best score

```json
{ "bestScore": 4200, "highestLevelCompleted": 4,
  "crystalsCollected": 11, "completedAt": "2026-12-19T13:35:00Z" }
```

(All zeroes with `completedAt: null` if nothing submitted yet.)

### Health (public)

#### `GET /api/health` — is the app (and its database) up?

```json
{ "status": "UP", "application": "neon-escape-backend",
  "database": "UP", "timestamp": "2026-12-19T14:00:48Z" }
```

Returns HTTP `200` when the application can query its database, and
HTTP `503` with `"status": "DOWN"` / `"database": "DOWN"` when it cannot,
so uptime monitors can rely on the status code. No connection details
are exposed. Unknown routes (e.g. `GET /api/nope`) return a JSON `404`,
and a wrong method on a known route returns `405` — never a `500`.

### Leaderboard (public)

#### `GET /api/leaderboard?page=0&size=10` — global leaderboard

One row per player: their best score and highest sector completed.
Sorted by best score descending; ties go to whoever achieved that score
first, then username A–Z. `page` is 0-based, `size` defaults to 10
(max 100). No private data (no emails) is ever included.

```json
{
  "content": [
    { "rank": 1, "username": "max", "bestScore": 9000, "highestLevelCompleted": 4 },
    { "rank": 2, "username": "zoe", "bestScore": 5000, "highestLevelCompleted": 3 }
  ],
  "page": 0, "size": 10, "totalElements": 2, "totalPages": 1
}
```

---

## Security notes

- Passwords are hashed with **BCrypt**; plain-text passwords are never
  stored, logged or returned.
- The JWT is delivered only as an **HttpOnly cookie** (`SameSite=Lax`,
  `Path=/`, `Secure` when `COOKIE_SECURE=true`), so frontend JavaScript
  cannot read or leak it. Nothing auth-related is kept in LocalStorage.
- **CSRF is enabled**: POSTs must present the `XSRF-TOKEN` cookie value in
  the `X-XSRF-TOKEN` header (double-submit), on top of `SameSite=Lax`.
- CORS uses an explicit origin allowlist (`CORS_ALLOWED_ORIGINS`) with
  credentials allowed — never `*`.
- Secrets come from environment variables. The values in `application.yml`
  are clearly-marked local-development defaults only.
- Logout expires the cookie. A JWT itself cannot be revoked server-side
  without a blocklist, so a copied token would remain valid until expiry
  (7 days by default, configurable) — see limitations.

## Testing

Backend integration tests (MockMvc, H2 test profile — no MySQL needed):

```bash
cd backend
./mvnw test
```

They cover registration (incl. cookie attributes and BCrypt storage),
duplicate username/email, validation, login success/failure, `/me` with
no/tampered token, logout, CSRF blocking, CORS preflight/credentials,
score submission/history/best, invalid-score rejection, per-player
isolation, leaderboard ordering/tie-breaking/pagination/privacy, the
`Secure` cookie flag, the health endpoint, 404/405 handling for unknown
routes, and that the backend serves the game frontend.

### Actual results (19 Dec 2026 verification run)

H2 test results are **not** treated as proof of MySQL compatibility;
MySQL was verified separately against a real server (below).

```text
$ mvn test
[INFO] Tests run: 21, Failures: 0, Errors: 0, Skipped: 0 -- in com.neonescape.NeonEscapeApiTest
[INFO] Tests run: 1, Failures: 0, Errors: 0, Skipped: 0 -- in com.neonescape.SecureCookieTest
[INFO] Tests run: 22, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS

$ mvn -DskipTests package
[INFO] BUILD SUCCESS        (target/neon-escape-backend-1.0.0.jar, 59 MB)
```

**Real MySQL 8.4 verification.** The packaged jar was run with the
default (MySQL) profile against a locally installed **MySQL 8.4.6**
Community Server (`SELECT VERSION()` → `8.4.6`). It started cleanly,
Hibernate created the `players` and `game_scores` tables, and a curl
end-to-end flow passed: `GET /api/health` → 200 `UP`, register → 201,
`/api/auth/me` → 200, score submit → 201, `/api/scores/my/best` → 200,
leaderboard → 200, logout → 204, `/me` after logout → 401, login → 200,
unknown route → 404. The rows were confirmed in MySQL itself, with the
password stored as a BCrypt hash (`$2a$…`). One transport caveat: in
the sandbox where this was verified, Java processes could not open
plain TCP connections (see "Known limitations"), so the JDBC connection
used MySQL's Unix socket via a socket-factory driver option; the SQL,
schema, authentication and API behaviour exercised are identical, and
the shipped configuration uses normal TCP (`localhost:3306`) as shown
above. Plain-TCP JDBC from Java in that specific sandbox remains
unverified for that environmental reason — it is not a code path
difference.

**Browser test (extended rerun).** Headless Chrome (chrome-headless-shell
159) driven by Puppeteer against the running app + MySQL 8.4: page load,
menu, **registration through the UI, logout, login through the UI**, game
start with HUD, keyboard movement/pause, leaderboard showing the submitted
score, mobile-viewport touch controls (emulated), and backend-unavailable
behaviour (game playable + "Online score submission failed" notice) —
**15 of 15 checks passed**, zero page errors. One honest caveat: the score
submission was triggered by dispatching the game's own `neon:game-ended`
event (the exact event the game fires on sector completion / victory /
game over) rather than by genuinely completing a level in the browser;
the submitted row (42,424 points) was then confirmed in MySQL and on the
leaderboard. Physical mobile/touch devices and Safari were not tested.

**Windows / deployment:** see [WINDOWS_SETUP.md](WINDOWS_SETUP.md) for
Windows 10/11 PowerShell instructions (prepared and cross-checked, not yet
executed on a physical Windows machine) and [DEPLOYMENT.md](DEPLOYMENT.md)
for production deployment (jar/Docker, HTTPS, secure cookies; not yet
deployed to a live environment). Production configuration template:
`.env.production.example` (placeholders only).

## Screenshots

Captured during the headless-Chrome verification run above (fonts fell
back to system fonts because the sandbox blocked Google Fonts):

![Main menu](docs/screenshots/menu.png)
![Register](docs/screenshots/register.png)
![Leaderboard](docs/screenshots/leaderboard.png)
![Login success](docs/screenshots/login-success.png)
![Leaderboard with submitted score](docs/screenshots/leaderboard-score.png)
![Mobile touch controls](docs/screenshots/mobile-touch.png)
![Offline notice](docs/screenshots/offline-notice.png)
![Gameplay](docs/screenshots/gameplay.png)

## Known limitations

- **Client-side scoring cannot be fully trusted.** The game runs in the
  browser, so a determined user can forge score submissions with a valid
  login. The server validates plausibility (bounded score/level/crystals)
  and binds scores to the authenticated player, but it cannot prove a
  score was earned. A competitive deployment would need server-side game
  simulation or replay verification.
- **JWT revocation:** logout clears the cookie, but an already-copied
  token stays valid until it expires. Shorten `JWT_EXPIRATION_MINUTES`
  or add a token blocklist if that matters for your deployment.
- **Schema management** uses Hibernate `ddl-auto: update` for simplicity.
  A larger production system should use Flyway/Liquibase migrations.
- **Leaderboard aggregation** sorts in the service layer after a grouped
  query — simple and correct at this scale; very large player counts
  would move sorting/pagination fully into SQL.
- The `dev` profile's H2 database is in-memory and loses data on restart;
  it exists only so the API can be tried without MySQL.
- Password reset / email verification are out of scope for this version.
- **`Packet for query is too large (7,566,701 > 65,535)` during
  development was not a MySQL setting.** Investigation evidence: the
  server's `max_allowed_packet` was 16 MB (MariaDB) / 64 MB (MySQL 8.4);
  a native client and a Python socket received the valid 82-byte server
  handshake, while a Java socket to the same port received 193 bytes of
  non-MySQL ASCII instead of a handshake — and the first four bytes of
  that banner decode to exactly the reported packet length 7,566,701.
  In other words, the sandbox intercepted Java's TCP connection and the
  driver misread the banner as a MySQL packet. Raising
  `max_allowed_packet` cannot fix that (docker-compose sets it
  explicitly anyway); on a normal machine the shipped TCP configuration
  works as documented. If you ever see this error, check what is
  actually answering on the database port before tuning MySQL.
- **First-login `Access denied` with MySQL 8.4 `caching_sha2_password`:**
  observed once per server restart in the verification sandbox when
  connecting over an insecure transport; logging in once with the
  `mysql` client (which populates the server's credential cache) or
  using TLS/`allowPublicKeyRetrieval=true` (already in the default JDBC
  URL) avoids it.

## Docker & live deployment status

Production stack: `Dockerfile` + `docker-compose.prod.yml` (app + MySQL
8.4, healthchecks, restart policies, persistent volume, app bound to
localhost behind an optional Caddy automatic-HTTPS profile). Full
instructions, hosting comparison (DigitalOcean $12/mo Droplet
recommended), exact owner steps for account/DNS/secrets, backup script
and a `scripts/verify-deployment.sh` checker are in
[DEPLOYMENT.md](DEPLOYMENT.md).

**Public URL: not yet deployed.** No live URL exists until the owner
completes the account/DNS steps in DEPLOYMENT.md §9 and the verification
script passes against the public HTTPS address. Container build/run
could not be executed in the development sandbox (no container-runtime
privileges); the Dockerfile passes hadolint, Compose renders cleanly,
and the healthcheck + verification script were run successfully against
the app with MySQL 8.4.6 locally.
