# NEON ESCAPE — Windows 10/11 Setup

> **Verification status:** these instructions were prepared and cross-checked
> against the project on Linux. They have **not** been executed on a physical
> Windows machine. The Maven wrapper scripts are the official Apache Maven
> Wrapper 3.3.2 scripts (`mvnw.cmd` uses CRLF line endings, enforced by
> `.gitattributes`); the wrapper downloads Maven 3.9.9 on first run, which
> requires a normal internet connection.

## 1. Install prerequisites

1. **JDK 21** — download Eclipse Temurin 21 (MSI) from
   <https://adoptium.net/temurin/releases/?version=21> and install with the
   "Set JAVA_HOME" and "Add to PATH" options ticked.
2. **MySQL 8.4** — either:
   - MySQL Installer / MySQL Community Server 8.4 from
     <https://dev.mysql.com/downloads/mysql/>, **or**
   - **Docker Desktop** from <https://www.docker.com/products/docker-desktop/>
     and use the included `docker-compose.yml` (easiest).
3. No separate Maven install is needed — the wrapper (`mvnw.cmd`) fetches it.

## 2. Verify the JDK (PowerShell)

```powershell
java -version          # expect: openjdk version "21.x"
echo $env:JAVA_HOME    # expect e.g. C:\Program Files\Eclipse Adoptium\jdk-21...
```

If `java` is not recognised, reopen PowerShell after installing, or set
`JAVA_HOME` manually in *Settings → System → About → Advanced system
settings → Environment Variables*.

## 3. Start MySQL

**Option A — Docker Desktop (recommended):**

```powershell
cd C:\path\to\neon-escape-fullstack
docker compose up -d
docker compose ps      # wait until the mysql service is "healthy"
```

This starts MySQL 8.4 on `localhost:3306` with database `neon_escape` and
the local-development user from `.env.example`.

**Option B — installed MySQL 8.4:** open MySQL Shell / Workbench as root and run:

```sql
CREATE DATABASE neon_escape;
CREATE USER 'neon'@'localhost' IDENTIFIED BY 'neon_dev_password';
GRANT ALL PRIVILEGES ON neon_escape.* TO 'neon'@'localhost';
```

(The password above is the project's **local-development default only** —
change it, and set `DB_PASSWORD` to match, for anything beyond your own PC.)

## 4. Configure environment variables (PowerShell, current session)

The backend defaults already match the docker-compose MySQL, so this step is
optional for local play. To set values explicitly:

```powershell
$env:DB_URL = "jdbc:mysql://localhost:3306/neon_escape?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME = "neon"
$env:DB_PASSWORD = "neon_dev_password"   # local dev only
$env:JWT_SECRET = "replace-with-a-long-random-string-at-least-32-chars"
# $env:COOKIE_SECURE = "true"            # only when serving over HTTPS
# $env:PORT = "8080"
```

## 5. Build, test and run

```powershell
cd C:\path\to\neon-escape-fullstack\backend
.\mvnw.cmd test                 # first run downloads Maven + dependencies
.\mvnw.cmd spring-boot:run      # starts backend + serves the game
```

Then open **http://localhost:8080** in your browser. The backend serves the
`frontend/` folder from the same origin, so the login cookie just works.
Tables are created automatically on first start. Stop with `Ctrl+C`.

Health check in a second PowerShell window:

```powershell
Invoke-RestMethod http://localhost:8080/api/health
# expect: status = UP, database = UP
```

## 6. Troubleshooting

- **`JAVA_HOME is not defined correctly`** — install JDK 21 (step 1) and
  reopen PowerShell; check `echo $env:JAVA_HOME`.
- **Wrapper download fails** — check your internet/proxy; the wrapper fetches
  Maven from `repo.maven.apache.org` on first run only.
- **`Access denied for user 'neon'`** — the MySQL user/password don't match
  `DB_USERNAME`/`DB_PASSWORD`, or (first login after a MySQL restart with
  `caching_sha2_password`) log in once with the `mysql` client; the default
  JDBC URL already sets `allowPublicKeyRetrieval=true`.
- **Port 8080 or 3306 in use** — set `$env:PORT` to a free port, or stop the
  conflicting service / change the compose port mapping.
- **Game loads but login fails** — confirm MySQL is running
  (`docker compose ps`) and `Invoke-RestMethod http://localhost:8080/api/health`
  reports `database = UP`. The game remains playable offline either way.
