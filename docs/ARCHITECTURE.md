# Project Zeno - Architecture

> Status: describes the architecture as implemented (Phases 1-10); finalized in
> Phase 12. Where a section names a source class, that class exists in the
> codebase today.

## 1. Goals and guiding principles

Project Zeno lets registered users upload static websites as ZIP archives and
publishes them at a unique URL. The architecture is driven by four rules:

1. **Uploaded content is hostile until proven otherwise.** Every archive is
   inspected before a single byte is written to disk, extracted into an isolated
   directory, and served from a dedicated, sandboxed hosting endpoint.
2. **Ownership always comes from the authenticated principal.** No request body
   or query parameter is ever trusted to decide *whose* data is being read or
   changed. Repository queries include the owner id in the lookup (for example
   `findByIdAndUserId`), which removes IDOR bugs structurally.
3. **Layered separation of concerns.** Controllers only deal with HTTP, services
   own business rules and transactions, repositories own persistence, storage
   classes own the filesystem, and DTOs isolate the API contract from entities.
4. **Configuration is environment driven.** Secrets (JWT signing key, database
   password) only come from environment variables; limits and URLs have safe
   defaults and can be tuned without code changes.

## 2. System context

```
+-----------------------------+          HTTPS / JSON           +---------------------------------------+
|  Browser                    |  Authorization: Bearer <jwt>  |  Spring Boot backend (port 8080)      |
|  React SPA (Vite, port 5173)| <----------------------------> |  /api/**   management REST API        |
|  - public marketing pages   |                                |  /sites/** static hosting engine      |
|  - authenticated dashboard  |                                |                                       |
+-----------------------------+                                +-----------------+---------------------+ |
                                                                                 |                     |
                                              +----------------------------------+                     |
                                              |                                                        |
                                    +---------v----------+                                  +----------v---------+
                                    |  MySQL 8 (zeno_db) |                                  |  Local filesystem  |
                                    |  Flyway migrations |                                  |  storage/sites/... |
                                    |  users, websites,  |                                  |  storage/tmp/...   |
                                    |  deployments       |                                  +--------------------+
                                    +--------------------+
```

- **Development:** SPA at `http://localhost:5173`, API and hosted sites at
  `http://localhost:8080`. Hosted URL example:
  `http://localhost:8080/sites/{username}/{projectSlug}/index.html`.
- **Production (documented, not enabled locally):** hosted sites are served from
  a separate origin (for example `https://{slug}.sites.example.com` or
  `https://sites.example.com`) so that untrusted HTML/JS can never reach the
  main application's origin, cookies or API. The hosting engine is already
  origin-agnostic because it streams content from the database + storage layer
  and never relies on cookies. Custom domains map to the same hosting handler.

## 3. Backend architecture

### 3.1 Layers

```
HTTP request
   |  (Spring Security filter chain: rate limit -> JWT authentication -> authorization)
   v
controller  ---- request/response DTOs + Bean Validation
   v
service     ---- business rules, ownership checks, @Transactional boundaries, audit events
   |            (storage / security helpers are plain Spring beans injected into services)
   v
repository  ---- Spring Data JPA interfaces
   v
MySQL 8     ---- schema owned by Flyway (Hibernate runs with ddl-auto: validate)
```

### 3.2 Package responsibilities (`com.zeno`)

| Package | Responsibility | Phase |
| ------- | -------------- | ----- |
| `config` | Typed configuration properties (`JwtProperties`, `SecurityProperties`, `CorsProperties`, `StorageProperties`, `HostingProperties`, `RateLimitProperties`), `SecurityConfig` (filter chain, CORS, headers), `AsyncConfig` (bounded `deploymentExecutor`). | 1, 3, 6, 7 |
| `controller` | REST controllers (`AuthController`, `AdminController`, `WebsiteController`, `UploadController`, `DashboardController`) and `HostingController`. Translate HTTP <-> services, return `ApiResponse` envelopes, never contain business logic. | 3, 4, 5, 7 |
| `dto` | Request/response records with Bean Validation annotations, grouped in sub-packages (`auth`, `website`, `dashboard`, `common`). Entities are never returned directly. | 2, 3, 4 |
| `entity` | JPA entities `User`, `Website`, `Deployment` and enums `UserRole`, `DeploymentStatus`. | 2 |
| `repository` | Spring Data JPA repositories with owner-scoped finders, pessimistic locking for uploads (`findForUpdate`), `WebsiteSpecifications` for filtered/sorted listing and pagination. | 2, 4 |
| `service` | Business services: authentication, website management, upload intake, deployment pipeline orchestration (`DeploymentPipeline`, `DeploymentStateService`, `DeploymentRecovery`), static hosting resolution, audit logging. | 3-7 |
| `security` | `JwtService`, `JwtAuthenticationFilter`, `AuthPrincipal`, `DatabaseUserDetailsService`, token revocation store, rate-limiting filter/service, JSON 401/403 handlers. | 3 |
| `exception` | Domain exceptions (`ApiException`, `NotFoundException`, `ConflictException`, `BadRequestException`, `UnauthorizedException`), `ErrorCodes` and `GlobalExceptionHandler` (`@RestControllerAdvice`) producing safe, consistent errors. | 3, 4 |
| `storage` | `StorageService` (confined storage layout, atomic release placement, quarantine, cleanup), `ArchiveRules` (shared path/extension/magic rules), `ArchiveValidator` (central-directory inspection), `SafeZipExtractor` (second-pass streaming extraction). All filesystem access for uploaded content goes through here. | 4, 5, 6 |
| `validation` | Custom validators: `@ValidPassword`, `@ValidUsername`. Archive entry names are validated by `ArchiveRules`. | 3 |
| `util` | Stateless helpers: `ClientIpResolver` (transport-level client IP extraction). | 3 |

### 3.3 API contract overview

All JSON endpoints are prefixed with `/api`. Successful responses use a single
envelope and error responses use a single error shape:

```jsonc
// success
{ "success": true, "message": "Website published", "data": { ... }, "timestamp": "2026-01-01T12:00:00Z" }

// error (no stack traces, no SQL, no file paths)
{
  "success": false,
  "code": "VALIDATION_FAILED",
  "message": "Please correct the highlighted fields.",
  "fieldErrors": { "email": "Must be a valid email address" },
  "path": "/api/auth/register",
  "timestamp": "2026-01-01T12:00:00Z"
}
```

| Method | Path | Auth | Purpose |
| ------ | ---- | ---- | ------- |
| POST | `/api/auth/register` | public (rate limited) | Create account, return JWT + user |
| POST | `/api/auth/login` | public (rate limited) | Log in with email **or** username |
| POST | `/api/auth/logout` | bearer | Revoke the current token (until expiry) |
| GET | `/api/auth/me` | bearer | Current user profile (extension needed by Profile page) |
| PUT | `/api/auth/change-password` | bearer | Change password, revoke older tokens (extension needed by Profile page) |
| POST | `/api/websites/upload` | bearer (rate limited) | Upload ZIP (multipart), create website + deployment, start async pipeline |
| GET | `/api/websites` | bearer | Paginated list of the caller's websites (`page`, `size`, `search`, `status`, `sort`) |
| GET | `/api/websites/{id}` | bearer, owner | Website details |
| PUT | `/api/websites/{id}` | bearer, owner | Update name / slug / description |
| DELETE | `/api/websites/{id}` | bearer, owner | Delete website, deployments and stored files |
| GET | `/api/websites/{id}/deployments` | bearer, owner | Deployment history for a website |
| GET | `/api/websites/{id}/status` | bearer, owner | Latest deployment status (polled by the upload page) |
| GET | `/api/dashboard` | bearer | Counts + recent activity for the dashboard (extension) |
| GET | `/api/admin/users` | bearer, ADMIN | Paginated user list (demonstrates role-based access control) |
| GET | `/sites/{username}/{projectSlug}/{*path}` | public | Static hosting engine |

`/api/auth/me`, `/api/auth/change-password`, `/api/dashboard` and
`/api/admin/users` are small extensions beyond the minimum endpoint list; they
are required by the Profile, Dashboard and role-based-access requirements.

### 3.4 Data model (implemented in Phase 2)

- **users**: `id`, `username` (unique), `full_name`, `email` (unique), `password`
  (BCrypt hash), `token_version` (default 0; incremented on password change to
  invalidate old JWTs), `role` (`USER` / `ADMIN`), `created_at`, `updated_at`.
- **websites**: `id`, `user_id` (FK -> users, `RESTRICT`), `project_name`, `project_slug`,
  `description`, `deployment_status`, `storage_path` (relative to storage root,
  internal only), `entry_file`, `created_at`, `updated_at`.
  Unique `(user_id, project_slug)`; index on `(user_id, deployment_status)`.
- **deployments**: `id`, `website_id` (FK -> websites, `RESTRICT`; the service
  layer deletes a website's deployments explicitly before the website),
  `deployment_version`, `status`, `uploaded_at`, `deployed_at`, `file_count`,
  `total_size`, `error_message` (safe, user-facing), `created_at`/`updated_at`.
  Unique `(website_id, deployment_version)`; indexes on `status` and `uploaded_at`.

Full column types, constraints and indexes are documented in
`docs/DATABASE.md` (Phase 2).

## 4. Upload and deployment pipeline (Phases 5, 6, 10)

Uploads are processed **asynchronously** so that the status values are real,
observable states rather than labels printed after the fact:

```
POST /api/websites/upload (multipart: file, projectName, projectSlug, description, optional websiteId)
  1. UploadController delegates to UploadService.upload() (@Transactional).
     Metadata is validated (projectName 2-80, slug pattern, description <= 500,
     .zip filename, non-empty file; metadata is ignored when websiteId is set).
     A new website's slug is generated from the name (with -2, -3, ... suffixes
     on collision) unless one is supplied.
  2. Redeploys lock the website row (findForUpdate, scoped to the owner) and
     reject a second concurrent deployment with 409 DEPLOYMENT_IN_PROGRESS.
     The new version number is max(version) + 1.
  3. The website (status UPLOADING) and Deployment (status UPLOADING) rows are
     saved, and the ZIP is streamed to tmp/upload-<uuid>/archive.zip with a
     running byte counter (413 PAYLOAD_TOO_LARGE, 400 INVALID_UPLOAD for empty).
  4. Response 202 Accepted { websiteId, deploymentId, deploymentVersion,
     status: "UPLOADING", url }.
  5. After the upload transaction commits, DeploymentPipeline.processAsync runs
     on the bounded deploymentExecutor (core 2, max 4, queue 50). Executor
     rejection marks the deployment FAILED and removes the staging directory.
       VALIDATING  -> ArchiveValidator opens the ZIP via Commons Compress ZipFile
                      (central directory = real sizes and Unix modes) and checks
                      every entry without extracting: path safety, depth,
                      symlink/special-file bits, extension allow-list,
                      nested-archive and executable rejection, magic bytes,
                      declared inflated size, entry count, duplicate/conflicting
                      paths, root index.html. Junk entries (__MACOSX/, .DS_Store,
                      Thumbs.db, desktop.ini) are skipped.
       EXTRACTING  -> SafeZipExtractor streams every accepted entry into a fresh
                      tmp/extract-<uuid>/ directory, re-applying all rules with
                      ZipFile (path confinement, CREATE_NEW, running byte and
                      file limits, no symlinks) and verifies root index.html.
       DEPLOYING   -> StorageService.placeRelease atomically moves the verified
                      directory to sites/<username>/<slug>/releases/v<version>
                      (same-filesystem rename; copy+delete fallback; stale
                      target quarantined), then the final transaction persists
                      storagePath, fileCount, totalSize, deployedAt, entryFile,
                      PUBLISHED and the website's status/storage_path.
       FAILED      -> any ArchiveValidationException stores its safe message;
                      unexpected errors store a generic message. The staging
                      directories and any un-published release directory are
                      removed in finally; the previous release stays live.
```

Status transitions: `UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING ->
PUBLISHED` or `FAILED` at any step. Each transition is its own short transaction
in `DeploymentStateService`, so no database transaction is held while reading or
writing files; failure marking uses `REQUIRES_NEW` so it survives a rolled-back
transaction. `PUBLISHED` is written only inside the final transaction after
files, metadata and the website's active release pointer are all consistent. If
the process crashes mid-flight, `DeploymentRecovery` marks non-terminal
deployments `FAILED` with a safe message on startup and cleans the staging area.
Because the update is a single-row pointer swap on `websites.storage_path` and
releases are immutable, readers never observe a half-published release.

### Storage layout

```
backend/storage/                            # ZENO_STORAGE_ROOT parent layout
├── tmp/                                    # ZENO_STAGING_ROOT, same filesystem as sites
│   ├── upload-<uuid>/archive.zip           # raw upload; always deleted after pipeline ends
│   ├── extract-<uuid>/                     # verified extraction target; moved or deleted
│   └── trash-<uuid>/                       # quarantined stale release dirs awaiting deletion
└── sites/                                  # ZENO_STORAGE_ROOT
    └── <username>/
        └── <project-slug>/
            └── releases/
                └── v<deploymentVersion>/ # immutable extracted site
                    ├── index.html
                    └── assets/...
```

- `websites.storage_path` holds a path **relative** to the storage root
  (`<username>/<project-slug>/releases/v3`), so the root can be moved or mounted
  on a volume without code changes. It is never returned by the API.
- Releases are immutable; publishing a new version atomically updates
  `storage_path` to the new release directory. Deleting a website removes the
  whole `<username>/<project-slug>` tree after the database transaction commits
  (via `StorageService.deleteWebsiteTree`, which logs and swallows failures so a
  committed deletion never turns into a 500).
- Staging and release roots live under the same storage root so the final move
  can be an atomic rename. If a stale directory already occupies a release path
  (for example after a crash), it is renamed into `tmp/trash-<uuid>` in one
  operation and deleted on a best-effort basis; `cleanStaging()` removes
  anything left in `tmp/` on startup. On Windows, deletion retries to tolerate
  transient locks from antivirus or sync clients.
- `StorageService` rejects any path that is not inside the storage root (or
  staging root for deletes), validates every `username`/`slug` path segment and
  never follows symbolic links during cleanup.

### Archive validation rules (implemented)

Both passes use Commons Compress `ZipFile`, which reads the **central
directory** (real uncompressed sizes and Unix mode bits) rather than trusting
the per-entry local headers.

| Risk | Control |
| ---- | ------- |
| Oversized upload | Servlet multipart limits (`ZENO_MAX_UPLOAD_SIZE` 10 MB, `ZENO_MAX_UPLOAD_REQUEST_SIZE` 12 MB) + running byte counter while streaming to staging (413 `PAYLOAD_TOO_LARGE`) |
| ZIP bomb | Declared uncompressed size check **and** running actual inflated-byte counter while reading every entry during validation and again during extraction (default 50 MB extracted, `ZENO_MAX_EXTRACTED_SIZE`); entry count limit (default 500, `ZENO_MAX_FILE_COUNT`); encrypted/unsupported-method entries rejected |
| Zip Slip / traversal | `ArchiveRules.validateEntryName` rejects absolute paths, drive/colon characters, backslashes, empty/`.`/`..` segments, control characters, `*?"<>|`, trailing dot/space and reserved Windows device names (CON, NUL, COM1, ...), path length > 300 and segment length > 200; extraction additionally confines every resolved path with `Path.startsWith` and `CREATE_NEW` |
| Symlinks / special files | Central-directory Unix mode check (`isUnixSymlink`) and `NOFOLLOW_LINKS` regular-file checks; nothing outside regular files and directories is extracted |
| Deep nesting / nested archives | Path depth (number of `/`-separated segments, including the file name) limited to 10 segments (`ZENO_MAX_ARCHIVE_DEPTH`); nested archive extensions (`.zip`, `.tar`, `.gz`, `.7z`, `.rar`, `.jar`, ...) rejected outright |
| Executable content | Extension allow-list of static web assets (HTML, CSS, JS, JSON, images, fonts, media, PDF, WASM, text); explicit rejection messages for archive and executable/script extensions (`.exe`, `.dll`, `.sh`, `.php`, `.jsp`, `.class`, ...); magic-byte checks reject PE, ELF, Mach-O, Java class and `#!` scripts regardless of extension |
| No-extension / unknown types | Files without an extension and any extension outside the allow-list are rejected |
| Duplicate / conflicting paths | Exact duplicates and case/prefix conflicts are rejected during validation; `CREATE_NEW` turns any residual collision into a failure; `__MACOSX/`, `.DS_Store`, `Thumbs.db` and `desktop.ini` are skipped as junk |
| Entry point | `index.html` (case-insensitive) must exist at the archive root and be a regular file; the stored `entryFile` is served for `/` |
| Overwrites | Extraction happens into a fresh server-named `tmp/extract-<uuid>` directory; existing files are never overwritten and another user's directory is never touched |
| Residue | `finally` cleanup of upload and extraction staging directories and of any un-published release directory; stale releases are quarantined; `DeploymentRecovery` and `cleanStaging()` clean `tmp/` on startup |

User-facing archive rejection messages are written to
`deployments.error_message` with the deployment marked `FAILED`; they never
contain storage paths or stack traces, and archive-provided names are stripped
of control characters and truncated (`ArchiveRules.displayName`).

## 5. Static hosting engine (Phase 7)

1. `GET /sites/{username}/{projectSlug}` and
   `GET /sites/{username}/{projectSlug}/{*path}` are handled by
   `HostingController` + `HostingService` (Spring's default static resource
   handler is never pointed at the storage directory). The bare URL answers
   `302 Found` to the trailing-slash URL.
2. `HostingService.resolve` looks up the website by owner username + slug and
   serves it only when `websites.storage_path` points to a real release
   directory. The website's latest deployment status is **not** the switching
   condition: a failed re-deployment sets the status to `FAILED` while
   `storage_path` still points at the previous immutable release, which stays
   live. Unknown users/slugs and websites that never published return a plain
   empty `404`.
3. Resolve the requested path inside `storageRoot + storagePath` segment by
   segment (`isSafeRequestPath`): reject empty, `.` and `..` segments,
   backslashes, colons, control characters and paths over 1024 characters,
   normalize, and require the result to start with the release directory. An
   empty path maps to the website's `entryFile` (root `index.html`); a directory
   path or trailing-slash path maps to `index.html` (case-insensitive) directly
   inside that directory. There is no SPA fallback. The final target must be a
   regular file (`NOFOLLOW_LINKS`) whose real path (after resolving symlinks)
   is still inside the real release directory.
4. Stream the file with an explicit, allow-listed MIME type (unknown
   allow-listed extensions fall back to `application/octet-stream`) and
   hardening headers written directly on the servlet response so they replace
   the Spring Security defaults:

```
Content-Type: <explicit allow-list, fallback application/octet-stream or 404>
X-Content-Type-Options: nosniff
Referrer-Policy: no-referrer
X-Frame-Options: DENY
Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline';
                        img-src 'self' data: blob:; font-src 'self' data:; media-src 'self'; connect-src 'self';
                        object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'
Cross-Origin-Resource-Policy: same-origin
Permissions-Policy: camera=(), microphone=(), geolocation=()
```

The CSP is configurable through `ZENO_HOSTED_CSP` (`app.hosting.csp`,
`HostingProperties`). `'unsafe-inline'` for scripts/styles keeps ordinary static
sites (inline `<script>`/`style`) working; because hosted content lives on its
own origin in production, it still cannot touch application cookies or the API.
Missing files, traversal attempts and unpublished sites return a plain 404 with
no body. Nothing is ever executed on the server; files are only read and
streamed.

## 6. Security architecture

| Requirement | Design |
| ----------- | ------ |
| Password storage | BCrypt (`BCryptPasswordEncoder`, strength configurable via `ZENO_BCRYPT_STRENGTH`, default 12). Hashes never leave the entity -> DTO mapper. Password length 8-64 with upper/lower/digit/special rules. Changing the password increments `users.token_version`, invalidating all older tokens. |
| JWT | HMAC-SHA signed with `ZENO_JWT_SECRET` (>= 256 bits, validated at startup, no default; JJWT selects HS256/HS384/HS512 from the key length). Claims: `sub` (user id), `username`, `role`, `tv` (token version), `jti`, `iss`, `iat`, `exp`. Expiration configurable (default 30 min). |
| Token validation | Signature, issuer, expiry checked on every request; user re-loaded from DB so deleted users, changed roles or a changed password take effect immediately; `jti` checked against the revocation store and `tv` compared with `users.token_version`. |
| Logout | Current token's `jti` is added to a revocation store until its natural expiry. In-memory for this single-node project; the interface allows a Redis-backed store for multi-node deployments. |
| Authorization / IDOR | Every website/deployment lookup is scoped by the authenticated user id. Admin-only routes use `@PreAuthorize("hasRole('ADMIN')")`. Ownership is never read from request data. |
| CSRF | Stateless bearer-token authentication: no cookies or browser-supplied credentials are accepted by the API, so cross-site requests cannot carry the token. Cookies are not used, and CORS is restricted to configured origins. The hosting endpoint is read-only GET. |
| CORS | Only `ZENO_CORS_ALLOWED_ORIGINS` origins, only the required methods/headers, credentials disabled. |
| Rate limiting | Sliding-window in-memory limiter keyed by client IP: `POST /api/auth/register`, `POST /api/auth/login` and `PUT /api/auth/change-password` share the "auth" bucket (default 10/min); `POST /api/websites/upload` uses the "upload" bucket (default 5/min). Rejections return 429 with `Retry-After`. |
| Input validation | Bean Validation on every DTO + custom validators; archive content validated on the server independently of the browser. |
| Safe errors | `GlobalExceptionHandler` maps exceptions to fixed codes/messages; stack traces, SQL messages and storage paths are never returned. Server error details go to logs/audit only. |
| Security headers | Spring Security defaults (nosniff, frame deny, cache control, HSTS behind HTTPS) on the API; the stricter set above on hosted content. |
| Audit logging | Dedicated `AUDIT` logger records registration, login success/failure, logout, password change, rate-limit hits, upload start/result, status transitions, updates and deletions with actor id, target, client IP and outcome. |
| Stored XSS / origin isolation | Hosted HTML is never embedded in the dashboard (opened with `noopener,noreferrer` in a new tab), served with restrictive headers, and designed to run from a separate production origin with no access to application cookies or API. Project names/descriptions are rendered as text by React (auto-escaping). |
| Secrets | Only via environment variables; `.env` is git-ignored; `.env.example` contains placeholders only. |

## 7. Frontend architecture

```
frontend/src/
├── main.jsx            React entry, mounts <App/>
├── App.jsx             AuthProvider + ToastProvider + BrowserRouter + AppRoutes
├── index.css           Tailwind import + small design-token layer
├── routes/             AppRoutes (route table), ProtectedRoute, GuestRoute, ScrollToTop
├── layouts/            PublicLayout (landing), AuthLayout (login/register), AppLayout (sidebar + topbar + mobile drawer)
├── pages/              LandingPage, LoginPage, RegisterPage, DashboardPage, UploadWebsitePage,
│                       MyWebsitesPage, WebsiteDetailsPage, ProfileSettingsPage, NotFoundPage
├── components/
│   ├── ui/             Alert, Badge, Button, Card, ConfirmDialog, EmptyState, Input, Logo, Modal,
│   │                   Pagination, Select, Skeleton, Spinner, StatusBadge, Textarea, TextField
│   └── common/         ActivityFeed, DeploymentTimeline, FileDropzone, PageHeader, StatCard, WebsiteTable
├── context/            AuthContext.jsx (AuthProvider) + auth-context.js (context object),
│                       ToastContext.jsx (ToastProvider) + toast-context.js
├── hooks/              useAuth, useToast, useCopyToClipboard, usePolling
├── services/           api.js (Axios instance + interceptors), authService.js, websiteService.js
├── utils/              constants.js, format.js, validators.js
├── test/               setup.js, utils.jsx (renderWithProviders, apiError, makeZipFile)
└── assets/             Static images/icons bundled by Vite
```

Routes: `/` (landing), `/login`, `/register` (guests only), and the protected
app shell with `/dashboard`, `/upload`, `/websites`, `/websites/:id`,
`/settings`; unknown paths render the not-found page. The context object and
the provider component live in separate files (`auth-context.js` /
`AuthContext.jsx`) so the files never collide on case-insensitive filesystems
and fast-refresh lint rules stay satisfied.

Key decisions:

- **Session handling:** the JWT and user summary are kept in `localStorage`
  under the `zeno.` prefix (`zeno.token`, `zeno.user`) and attached by an Axios
  request interceptor. On startup a stored token is validated against
  `GET /api/auth/me`. A 401 on any authenticated request clears storage, marks
  the session as expired and lets `ProtectedRoute` redirect to `/login` with
  the originally requested location and an "expired" notice. `GuestRoute` sends
  signed-in users back to that location or to `/dashboard`. After a successful
  password change the frontend clears the session and sends the user to
  `/login` with a "password changed, sign in again" notice, because the backend
  invalidates all previous tokens.
- **Forms:** React Hook Form with client-side rules in `utils/validators.js`
  that mirror (never replace) backend validation. Server `fieldErrors` are
  mapped back onto form fields and general errors are shown as alerts/toasts.
  `useWatch` is used for reactive field values so React Compiler lint rules
  stay satisfied.
- **Upload UX:** `FileDropzone` (drag-and-drop or browse) validates extension
  and size locally for fast feedback, uploads with progress reporting via
  `onUploadProgress`, then polls `GET /api/websites/{id}/status` with
  `usePolling` and renders the real backend status
  (`UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED/FAILED`)
  with safe error messages. The website details page polls deployments and
  status while a deployment is in progress and offers redeploy, edit, copy URL
  and delete actions. Hosted links use `target="_blank"` with
  `rel="noopener noreferrer"`.
- **Design language:** yellow and black theme — charcoal cards (`#141414`) on a
  black canvas (`#0a0a0a`), near-white ink (`#fafafa`), muted warm-gold
  secondary text (`#b0aa8a`), yellow accent (`#facc15`, hover `#eab308`) with
  black text on primary buttons, warm hairline borders (`#2b2a21`),
  dark-tuned success/error/warning colours, 8-10px radii, system sans font
  stack, Lucide icons, no decorative gradients or animations beyond subtle
  hover transitions. The yellow/black palette is defined centrally in
  `src/index.css`: the `zeno-*` tokens plus `@theme` overrides for the
  Tailwind `blue`, `slate`, `emerald`, `red` and `amber` scales, so existing
  component utility classes render in the new palette.
- **Testing:** Vitest + Testing Library with `jsdom`; API modules are mocked per
  test so UI behaviour (validation messages, loading/error states, routing and
  session handling, upload polling, website management flows) is verified
  without a running backend. 13 test files / 83 tests; `utils`, `services` and
  `context` have unit tests and every page/layout has interaction tests. The
  test profile shortens polling intervals via `vi.mock('../utils/constants')`
  and uses shared helpers from `src/test/utils.jsx`.

## 8. Key design decisions and trade-offs

1. **Async deployment pipeline** (instead of processing everything inside the
   upload request) gives truthful status polling and a responsive UI. The cost
   is an executor plus startup recovery for interrupted deployments.
2. **Immutable versioned releases** make re-deployments safe (a failed upload
   never corrupts the live site) and give deployment history real meaning. Disk
   usage grows with each version; deleting a website removes all releases.
3. **"Archive nesting depth"** is enforced as directory depth inside the ZIP
   (maximum path segments). Nested archive files are rejected outright, which is
   stricter than a depth limit and simpler to reason about.
4. **In-memory rate limiter and token revocation store** keep Phase 11 free of
   extra infrastructure and are correct for a single backend instance. Both sit
   behind small interfaces so Redis can replace them when the app is scaled out.
5. **JWT revocation on password change:** every token carries a `tv` claim
   equal to `users.token_version` at issue time. Changing the password
   increments `token_version`, so all older tokens stop validating on their next
   request, forcing other sessions to log in again. Per-token logout uses the
   `jti` claim and the in-memory revocation store.
6. **Frontend session storage in `localStorage`:** keeps the user signed in
   across reloads without cookies (so CSRF does not apply). The trade-off is
   that any XSS in the dashboard origin could read the token; mitigations are
   React's auto-escaping, never embedding hosted HTML in the app origin,
   restrictive hosted-site headers/CSP and short token lifetimes.
7. **Future extensions:** custom domains (a `domains` table + host-header
   routing in the hosting controller), cloud object storage (a second
   `StorageService` implementation), CDN invalidation hooks and
   separate-origin hosting deployment are isolated behind existing interfaces
   and do not require schema rewrites.

## 9. Development sequence

| Phase | Deliverable | Verification | Status |
| ----- | ----------- | ------------ | ------ |
| 1 | Skeleton, configuration contract, toolchain | `mvn test`, `npm run build`, `npm test` | ✅ |
| 2 | Flyway schema, entities, repositories, enums | Repository tests on H2 + `ddl-auto: validate` on MySQL | ✅ |
| 3 | Auth APIs, JWT, Spring Security, error handling | Auth integration tests (register/login/me/change-password/401/403) | ✅ |
| 4 | Website CRUD + dashboard APIs with ownership checks | Controller/service tests incl. IDOR attempts | ✅ |
| 5 | ZIP upload + validation engine | Unit/integration tests for invalid ZIP, traversal, bombs, limits, missing index | ✅ |
| 6 | Safe extraction + storage service | Extraction tests, cleanup tests, path confinement tests | ✅ |
| 7 | Hosting engine | MockMvc tests for HTML/CSS/JS/images, nested paths, 404, traversal, headers | ✅ |
| 8 | React foundation, design system, layouts | `npm run build`, lint, component tests | ✅ |
| 9 | Auth + dashboard + website pages wired to API | Frontend tests + manual end-to-end run | ✅ |
| 10 | Status polling, deployment history, error UX | End-to-end upload/delete verification | ✅ |
| 11 | Security hardening review + full automated suites | All backend/frontend tests green | ✅ |
| 12 | README, API/DB/security/install/testing docs, local deployment | Follow-up run-through from docs on a clean database | ✅ |
