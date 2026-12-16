# Project Zeno - Installation and Local Deployment

This guide walks through everything needed to run Project Zeno on a developer
machine or a local server: prerequisites, MySQL setup, configuration, running
the backend and frontend in development, building and running the packaged JAR,
serving the production frontend, a live end-to-end verification walkthrough and
troubleshooting.

For the automated test suites (which do **not** need MySQL) see
[TESTING.md](TESTING.md).

## 1. Prerequisites

| Tool | Supported version | Notes |
| ---- | ----------------- | ----- |
| JDK | 21 or newer | The backend compiles with `--release 21`, so any JDK >= 21 works. Verified with JDK 25.0.2. |
| Maven | 3.9+ | Used to build, test and package the backend. Verified with 3.9.13. |
| Node.js | 20.19+ or 22.12+ | Required by Vite 8. Verified with Node 24.14.0. |
| npm | 10+ | Ships with Node. Verified with 11.9.0. |
| MySQL | 8.x | Verified against MySQL 8.4.8 on port 3306. |

No Docker or other external services (Redis, message broker) are required. JWT
token revocation and rate limiting are in-memory in this single-node project.

## 2. Database setup (MySQL 8)

The application expects a schema named `zeno_db` and a dedicated least-privilege
user. **Do not use the MySQL `root` account for the application.** Run the
following as a MySQL administrator (for example `mysql -u root -p`):

```sql
CREATE DATABASE zeno_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE USER 'zeno'@'localhost' IDENTIFIED BY '<strong-password>';
CREATE USER 'zeno'@'127.0.0.1' IDENTIFIED BY '<strong-password>';

GRANT ALL PRIVILEGES ON zeno_db.* TO 'zeno'@'localhost';
GRANT ALL PRIVILEGES ON zeno_db.* TO 'zeno'@'127.0.0.1';
FLUSH PRIVILEGES;
```

- Both host entries are created because `localhost` may resolve to either IPv4
  (`127.0.0.1`) or IPv6 (`::1`) depending on the operating system and driver.
  Add `'zeno'@'::1'` if your system resolves `localhost` to IPv6 and the
  connection is refused for the user.
- `GRANT ALL PRIVILEGES ON zeno_db.*` is scoped to that single schema and is
  what Flyway needs to create its history table and the application tables.
- Replace `<strong-password>` with a randomly generated password; never reuse
  the administrator password.

You do **not** need to run any SQL scripts manually. On startup Flyway applies
every migration under `backend/src/main/resources/db/migration/`
(`V1__init_schema.sql`, `V2__add_user_token_version.sql`) and Hibernate only
validates the entity mapping against the resulting schema
(`spring.jpa.hibernate.ddl-auto: validate`). If the schema and entities ever
disagree, the application refuses to start with a validation error.

The JDBC URL is built from environment variables as:

```
jdbc:mysql://<ZENO_DB_HOST>:<ZENO_DB_PORT>/<ZENO_DB_NAME>?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC
```

`createDatabaseIfNotExist=true` is a convenience for local development; in
production create the database and grant privileges explicitly as shown above.

## 3. Configuration (`.env`)

Templates contain placeholders only:

- Root `.env.example` - backend configuration (database, JWT, limits, rate
  limiting, hosting CSP, storage paths) plus `VITE_API_BASE_URL`.
- `frontend/.env.example` - frontend configuration (`VITE_API_BASE_URL`).

**Local development (recommended):** copy the template and fill in real values:

```powershell
Copy-Item .env.example .env
```

```bash
cp .env.example .env
```

Then edit `.env`:

1. Set `ZENO_DB_USERNAME=zeno` and `ZENO_DB_PASSWORD=<the password you chose>`.
2. Set `ZENO_JWT_SECRET` to a long random value, at least 32 bytes. Examples:

   ```bash
   openssl rand -base64 48
   ```

   ```powershell
   $bytes = New-Object byte[] 48
   [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
   [Convert]::ToBase64String($bytes)
   ```

3. Leave the other values at their defaults unless you need different limits,
   ports or origins.

The backend imports an optional `.env` file from the backend working directory
or the repository root via Spring Boot's `spring.config.import`
(`optional:file:./.env[.properties]` and `optional:file:../.env[.properties]`).
Real operating-system environment variables always take precedence over values
from the file. The `.env` file is git-ignored and must never be committed.

**Frontend:** `VITE_API_BASE_URL` defaults to `http://localhost:8080` in code,
so no `frontend/.env` is strictly required for local development. Create
`frontend/.env` from `frontend/.env.example` if your backend runs on another
host or port:

```
VITE_API_BASE_URL=http://localhost:8080
```

Only variables prefixed with `VITE_` reach the browser bundle. Never put
secrets, passwords or private keys in `VITE_` variables.

### Environment variable reference

| Variable | Default | Purpose |
| -------- | ------- | ------- |
| `ZENO_DB_HOST` / `ZENO_DB_PORT` / `ZENO_DB_NAME` | `localhost` / `3306` / `zeno_db` | MySQL location and schema. |
| `ZENO_DB_USERNAME` / `ZENO_DB_PASSWORD` | `zeno` / *(empty)* | Least-privilege database credentials. |
| `ZENO_DB_POOL_SIZE` | `10` | HikariCP connection pool size. |
| `ZENO_SERVER_PORT` | `8080` | Backend HTTP port (API + hosted sites). |
| `ZENO_FRONTEND_URL` | `http://localhost:5173` | Public URL of the React app. |
| `ZENO_CORS_ALLOWED_ORIGINS` | `http://localhost:5173` | Comma-separated browser origins allowed to call the API. |
| `ZENO_JWT_SECRET` | *(none - required)* | HMAC signing key, >= 32 bytes. Startup fails if missing or too short. |
| `ZENO_JWT_ISSUER` | `zeno` | JWT `iss` claim. |
| `ZENO_JWT_EXPIRATION_MINUTES` | `30` | Access token lifetime. |
| `ZENO_BCRYPT_STRENGTH` | `12` | BCrypt work factor (4-31). |
| `ZENO_STORAGE_ROOT` | `./storage/sites` | Published site releases. Relative to the backend working directory. |
| `ZENO_STAGING_ROOT` | `./storage/tmp` | Temporary upload/staging area. Keep it on the same filesystem as the storage root. |
| `ZENO_MAX_UPLOAD_SIZE` | `10MB` | Maximum uploaded ZIP size. |
| `ZENO_MAX_UPLOAD_REQUEST_SIZE` | `12MB` | Maximum whole multipart request size. |
| `ZENO_MAX_EXTRACTED_SIZE` | `50MB` | Maximum total extracted size (ZIP-bomb protection). |
| `ZENO_MAX_FILE_COUNT` | `500` | Maximum files in one archive. |
| `ZENO_MAX_ARCHIVE_DEPTH` | `10` | Maximum path depth (segments) inside an archive. |
| `ZENO_HOSTED_CSP` | restrictive built-in policy | `Content-Security-Policy` header sent with hosted files (see `backend/src/main/resources/application.yml` and `.env.example`). |
| `ZENO_RATE_LIMIT_ENABLED` | `true` | Enable per-IP rate limiting on auth and upload endpoints. |
| `ZENO_RATE_LIMIT_AUTH_PER_MINUTE` | `10` | Per-IP requests per minute for `/api/auth/register`, `/api/auth/login` and `PUT /api/auth/change-password` (shared bucket). |
| `ZENO_RATE_LIMIT_UPLOAD_PER_MINUTE` | `5` | Per-IP requests per minute for `POST /api/websites/upload`. |
| `VITE_API_BASE_URL` | `http://localhost:8080` | Backend base URL compiled into the frontend bundle. |

Storage paths are resolved relative to the backend process's working directory.
When running `mvn spring-boot:run` or `java -jar target/...` from `backend/`,
the default storage location is `backend/storage/` (git-ignored).

## 4. Run the backend in development

From the repository root:

```powershell
cd backend
mvn spring-boot:run
```

or first run the tests/package, then start the JAR (see section 5):

```powershell
mvn -B -ntp test
mvn -DskipTests package
java -jar target\zeno-backend-1.0.0-SNAPSHOT.jar
```

Expected startup log lines:

```
Flyway ... Successfully applied ... migrations (or: Current version of schema `zeno_db`: 2)
Tomcat started on port 8080 (http) with context path '/'
Started ZenoApplication in ... seconds
```

The backend listens on `http://localhost:8080` and serves:

- REST API under `/api/**`
- Public static hosting under `/sites/{username}/{projectSlug}/...`

There is no dedicated health-check endpoint; confirm the server is up by
calling any public endpoint or the hosted route (see section 7).

Flyway 11.7.2 logs a harmless warning that MySQL 8.4 is newer than its tested
range (8.1). Migrations still apply normally and the warning can be ignored.

## 5. Run the backend as a packaged JAR

Build the executable (fat) JAR:

```powershell
cd backend
mvn -B -ntp test
mvn -B -ntp -DskipTests package
```

The artifact is `backend/target/zeno-backend-1.0.0-SNAPSHOT.jar` (about 61 MB).
Run it from the `backend/` directory so the relative `.env` import and default
storage paths resolve as expected:

```powershell
java -jar target\zeno-backend-1.0.0-SNAPSHOT.jar
```

To override settings without editing `.env`, set environment variables before
starting the process, for example:

```powershell
$env:ZENO_SERVER_PORT = '18080'
$env:ZENO_STORAGE_ROOT = 'D:\zeno\sites'
$env:ZENO_STAGING_ROOT = 'D:\zeno\tmp'
java -jar target\zeno-backend-1.0.0-SNAPSHOT.jar
```

In production, provide configuration through the process environment or your
secret manager rather than a `.env` file, serve the API and hosted sites over
HTTPS, and restrict `ZENO_CORS_ALLOWED_ORIGINS` to the exact frontend origin.

## 6. Run the frontend

From the repository root:

```powershell
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. The Vite dev server runs on port 5173 (strict);
the backend's default CORS allow-list and `ZENO_FRONTEND_URL` expect that
origin. If you change the frontend port, update `ZENO_CORS_ALLOWED_ORIGINS`
(and optionally `ZENO_FRONTEND_URL`) in the backend `.env` and restart the
backend.

Other scripts (run inside `frontend/`):

| Command | Purpose |
| ------- | ------- |
| `npm run dev` | Start the Vite dev server on port 5173. |
| `npm run build` | Type-free production bundle in `dist/` (Vite + React plugin + Tailwind). |
| `npm run preview` | Preview the production bundle locally on port 4173. |
| `npm run lint` | ESLint over the whole frontend (must report 0 problems). |
| `npm test` | Vitest run (13 files, 83 tests). |
| `npm run test:watch` | Vitest in watch mode. |

Note: `npm run preview` serves the app on `http://localhost:4173`, which is
**not** in the default CORS allow-list. When previewing, either add
`http://localhost:4173` to `ZENO_CORS_ALLOWED_ORIGINS` in `.env` and restart
the backend, or set `VITE_API_BASE_URL` appropriately and rebuild.

## 7. Production-style local walkthrough

This section describes a manual end-to-end verification against a real MySQL
database and a packaged JAR. Automated tests already cover these flows on H2
and in jsdom; this walkthrough confirms the real database, storage and HTTP
headers.

1. Start the packaged backend on port 18080 (to avoid clashing with any other
   dev server) with a temporary storage location and relaxed rate limits if you
   plan to run many requests:

   ```powershell
   cd backend
   $env:ZENO_SERVER_PORT = '18080'
   $env:ZENO_STORAGE_ROOT = "$env:TEMP\zeno-live\sites"
   $env:ZENO_STAGING_ROOT = "$env:TEMP\zeno-live\tmp"
   $env:ZENO_RATE_LIMIT_AUTH_PER_MINUTE = '100'
   $env:ZENO_RATE_LIMIT_UPLOAD_PER_MINUTE = '50'
   java -jar target\zeno-backend-1.0.0-SNAPSHOT.jar
   ```

   The root `.env` must exist with real database credentials and a real
   `ZENO_JWT_SECRET`; the environment variables above override only the port,
   storage roots and rate limits.

2. Register a user:

   ```powershell
   $body = @{ fullName = 'Demo User'; username = 'demo_user'; email = 'demo@example.com'; password = 'DemoPass#2026' } | ConvertTo-Json
   $auth = Invoke-RestMethod -Method Post -Uri http://localhost:18080/api/auth/register -ContentType 'application/json' -Body $body
   $token = $auth.data.accessToken
   ```

   Password policy: 8-64 characters with upper-case, lower-case, digit and
   special character. Usernames are 3-30 characters (letters, digits,
   underscores; normalized to lower case). Emails and usernames are unique
   case-insensitively.

3. Create a small static site ZIP with a root `index.html`:

   ```powershell
   $zipPath = "$env:TEMP\zeno-site.zip"
   Remove-Item $zipPath -ErrorAction SilentlyContinue
   Add-Type -AssemblyName System.IO.Compression.FileSystem
   $staging = "$env:TEMP\zeno-site-src"
   Remove-Item $staging -Recurse -Force -ErrorAction SilentlyContinue
   New-Item -ItemType Directory -Force -Path "$staging\css" | Out-Null
   Set-Content "$staging\index.html" '<!doctype html><html><head><link rel="stylesheet" href="css/style.css"></head><body><h1>Hello Zeno</h1></body></html>'
   Set-Content "$staging\css\style.css" 'body { font-family: sans-serif; }'
   [System.IO.Compression.ZipFile]::CreateFromDirectory($staging, $zipPath)
   ```

   Important: the archive must contain `index.html` at its root. If you zip a
   parent folder, the root will be that folder instead and validation fails
   with "Missing index.html".

4. Upload the archive as a new website:

   ```powershell
   $zipForCurl = $zipPath.Replace('\', '/')
   $upload = curl.exe -s -X POST http://localhost:18080/api/websites/upload `
     -H "Authorization: Bearer $token" `
     -F "file=@$zipForCurl;type=application/zip" `
     -F "projectName=Demo Site" `
     -F "projectSlug=demo-site" `
     -F "description=First deployment" | ConvertFrom-Json
   $websiteId = $upload.data.websiteId
   ```

   The response is `202 Accepted` with `websiteId`, `deploymentId`,
   `deploymentVersion: 1`, `status: "UPLOADING"` and
   `url: "/sites/demo_user/demo-site/"`.

5. Poll the deployment status until it is terminal:

   ```powershell
   do {
     Start-Sleep -Milliseconds 500
     $status = Invoke-RestMethod -Uri "http://localhost:18080/api/websites/$websiteId/status" -Headers @{ Authorization = "Bearer $token" }
   } while ($status.data.status -notin @('PUBLISHED', 'FAILED'))
   $status.data | ConvertTo-Json -Depth 4
   ```

   Expect `status: "PUBLISHED"`, `live: true`, `activeVersion: 1`, and
   `latestDeployment` with `fileCount: 2`, `active: true`, nonzero `totalSize`.

6. Fetch the hosted site and check the hardening headers:

   ```powershell
   curl.exe -s -i http://localhost:18080/sites/demo_user/demo-site/
   ```

   Expect `200 OK`, `Content-Type: text/html;charset=UTF-8` (or `text/html`),
   the HTML body, and headers `X-Content-Type-Options: nosniff`,
   `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`,
   `Content-Security-Policy: ...`, `Cross-Origin-Resource-Policy: same-origin`,
   `Permissions-Policy: camera=(), microphone=(), geolocation=()` and
   `Cache-Control: no-cache`. A bare request without the trailing slash
   (`/sites/demo_user/demo-site`) returns `302` to the trailing-slash URL.

7. Redeploy a new version and confirm failed redeploys keep the old release
   live:

   - Build a second ZIP with the same root `index.html` but new content and
     upload it with `-F "websiteId=$websiteId"` (do not send metadata fields).
   - Poll until `PUBLISHED`; `activeVersion` becomes `2`, and the hosted page
     shows the new content.
   - Upload a third ZIP with `-F "websiteId=$websiteId"` that has no root
     `index.html`. The pipeline ends in `FAILED`; the website status mirrors
     `FAILED`, but `status.data.live` stays `true`, `activeVersion` stays `2`
     and the hosted URL continues to serve version 2.

8. Exercise the remaining API surface quickly:

   - `GET /api/dashboard` returns totals and recent deployments.
   - `GET /api/websites?page=0&size=10&search=demo&status=PUBLISHED&sort=name,asc`
     returns the paginated list.
   - `GET /api/websites/{id}/deployments` lists versions with an `active` flag.
   - `PUT /api/websites/{id}` renames the project or changes the slug; the
     storage directory moves and the old URL returns 404.
   - `DELETE /api/websites/{id}` removes the website, deployments and stored
     files; the hosted URL returns 404.
   - `POST /api/auth/logout` revokes the current token (`GET /api/auth/me`
     then returns 401).
   - `PUT /api/auth/change-password` invalidates all previously issued tokens;
     log in again with the new password.

9. Clean up: stop the backend process, delete the temporary storage directory
   (`$env:TEMP\zeno-live`) and delete the demo user and websites from
   `zeno_db` if you do not want to keep them. The database schema itself
   (including `flyway_schema_history`) stays in place.

The verification performed for this project executed 110 HTTP assertions in
this order plus direct database checks (Flyway versions 1 and 2, BCrypt `$2a$`
hashes, incremented `token_version`, admin-role access, relative `storage_path`
and storage cleanup), with all checks passing and no server errors logged. See
[TESTING.md](TESTING.md) for the detailed results.

## 8. Serving the production frontend

1. Build the frontend with the production API URL. Because Vite inlines
   `VITE_API_BASE_URL` at build time, set it before building:

   ```powershell
   cd frontend
   $env:VITE_API_BASE_URL = 'https://api.example.com'
   npm ci
   npm run build
   ```

   The static output is in `frontend/dist/`.

2. Serve `frontend/dist/` with any static web server or reverse proxy (Nginx,
   Caddy, IIS, a CDN bucket, ...). Because the app uses client-side routing,
   configure a fallback that serves `index.html` for unknown non-API paths
   (for example Nginx `try_files $uri $uri/ /index.html;`).

3. Configure the backend:
   - `ZENO_CORS_ALLOWED_ORIGINS=https://app.example.com` (exact origin, comma
     separated if needed)
   - `ZENO_FRONTEND_URL=https://app.example.com`
   - a strong random `ZENO_JWT_SECRET`
   - `ZENO_STORAGE_ROOT` and `ZENO_STAGING_ROOT` on a persistent disk, on the
     same filesystem, writable by the backend process and not inside the web
     server's document root.

### Hosted sites on an isolated origin (important)

In local development the API, frontend and hosted sites share one hostname
(`localhost`) on different ports, which is acceptable for testing. In
production, serve `/sites/**` from a **separate origin** than the dashboard and
API - for example `https://sites.example.com` via a reverse proxy pointing
`/sites/**` at the backend while the API stays on `https://api.example.com` and
the dashboard on `https://app.example.com`. Uploaded HTML/JS runs in the
browser; an isolated origin ensures it cannot read the dashboard's stored token
or call the API with the user's credentials. The API returns site paths
relative (`/sites/<username>/<slug>/`), so the frontend's hosted-link helper
prepends the configured API origin (`VITE_API_BASE_URL`). If sites live on a
different origin, adjust how hosted URLs are built in
`frontend/src/utils/format.js` (or terminate the site domain at the same path
through your proxy). Tighten `ZENO_HOSTED_CSP` if your users' sites do not need
inline scripts/styles; the default allows `'unsafe-inline'` for scripts and
styles so ordinary static sites work.

### Reverse proxy notes

- The rate limiter keys on the transport-level remote address
  (`request.getRemoteAddr()`); `X-Forwarded-For` is deliberately not trusted.
  If the backend runs behind a reverse proxy, configure Spring Boot's forward
  header handling (for example `SERVER_FORWARD_HEADERS_STRATEGY=native` for
  Tomcat's `RemoteIpValve` with trusted proxy settings) so the remote address
  reflects the real client.
- The in-memory token revocation store and rate limiter are correct for a
  single backend instance. For multiple instances, replace them with shared
  stores (for example Redis) behind the existing `TokenRevocationStore` and
  `RateLimitService` abstractions.
- Set appropriate request body limits in the reverse proxy at or above
  `ZENO_MAX_UPLOAD_REQUEST_SIZE` (default 12 MB) so multipart uploads are not
  cut off before Spring's own size validation returns a clean 413.

## 9. Troubleshooting

| Symptom | Likely cause and fix |
| ------- | -------------------- |
| Backend fails to start with "JWT secret must be at least 32 bytes" (or similar) | `ZENO_JWT_SECRET` is missing or too short. Set a long random secret in `.env` or the environment. |
| `Access denied for user 'zeno'@'localhost'` | Wrong `ZENO_DB_PASSWORD`, or the MySQL user was not created for the host the driver resolves to. Create the user for `localhost` and `127.0.0.1` (see section 2). |
| `Unknown database 'zeno_db'` or Flyway fails with a permission error | The `zeno` user is missing `GRANT ALL PRIVILEGES ON zeno_db.*`, or the database was not created with `utf8mb4`. Re-run the section 2 SQL. |
| `Schema-validation: missing table` / Hibernate validation failure | Flyway did not run (for example disabled or wrong datasource) or the schema was modified manually. Let Flyway migrate a clean `zeno_db`; Hibernate must not create tables. |
| `Web server failed to start. Port 8080 was already in use` | Another process uses the port. Stop it or set `ZENO_SERVER_PORT` to a free port and update `VITE_API_BASE_URL` / CORS origins accordingly. |
| Frontend requests fail with a CORS error | The browser origin is not in `ZENO_CORS_ALLOWED_ORIGINS` (default `http://localhost:5173`). Add the exact origin (scheme, host, port) and restart the backend. |
| `429 Too Many Requests` with `Retry-After` | Per-IP rate limit hit (auth bucket defaults to 10/min, upload to 5/min). Wait for the window to pass or raise the limits for local testing. Do not disable rate limiting in production. |
| Upload returns `413 PAYLOAD_TOO_LARGE` | The ZIP exceeds `ZENO_MAX_UPLOAD_SIZE` (10 MB) or the multipart request exceeds `ZENO_MAX_UPLOAD_REQUEST_SIZE` (12 MB). |
| Upload returns `400 INVALID_UPLOAD` | The multipart request was malformed or the `file` part was missing/empty. Send multipart form data with a `file` field. |
| Upload is accepted (202) but deployment ends `FAILED` with "Missing index.html at the archive root" | The ZIP does not contain `index.html` at its root. Zip the contents of the site folder, not the folder itself. |
| Deployment fails with executable/unsupported archive errors | The archive contains blocked types (`.exe`, scripts, nested archives, symlinks, ...) or a file whose content looks like an executable (magic bytes), or paths with traversal/unsafe names. See `docs/ARCHITECTURE.md` section 4 for the rules. |
| A previously published site still loads after a failed redeploy | Expected: failed deployments never take the active release offline. The website status mirrors the failed deployment; the hosted URL serves the last published version. |
| Frontend shows the sign-in page with "session expired" right after starting | The stored token is expired, revoked or from a different `ZENO_JWT_SECRET`. Sign in again. Changing the backend JWT secret invalidates all existing sessions by design. |
| Windows: tests intermittently fail with `AccessDeniedException` deleting staging directories | The repository is inside OneDrive (or another sync/antivirus tool) that briefly locks freshly created directories. The test profile already stores test data under the OS temp directory (`${java.io.tmpdir}/zeno-test-storage`). If you still see locks, exclude the project folder from real-time sync or run the build from a non-synced path. |
| `npm run lint` or `npm test` fails on case-sensitive imports | Context objects live in `auth-context.js` / `toast-context.js` (providers in `AuthContext.jsx` / `ToastContext.jsx`). Always import the context from the explicit `-context.js` path. |
