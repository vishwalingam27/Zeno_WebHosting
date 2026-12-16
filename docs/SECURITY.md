# Project Zeno - Security

> Describes the security controls implemented in the code today (finalized in
> Phase 12). Each section names the relevant source classes so every claim can
> be checked against the code and the automated tests listed in
> `docs/TESTING.md`.

## Authentication and access control (Phase 3)

### Password storage

- BCrypt via Spring Security's `BCryptPasswordEncoder`.
- Work factor is configurable with `ZENO_BCRYPT_STRENGTH` (default `12`; the
  test profile uses `4` for speed). Verified on MySQL: stored hashes look like
  `$2a$12$...` (60 characters) and never match the plaintext.
- Password policy: 8-64 characters with uppercase, lowercase, digit and special
  character. The 64-character cap keeps every password below BCrypt's 72-byte
  input limit.
- Password hashes never leave the backend: `UserResponse` has no password field,
  `User.toString()` excludes it, and audit logs never include credentials.

### JWT access tokens

- HMAC-SHA signed with `ZENO_JWT_SECRET` (JJWT's `Keys.hmacShaKeyFor` picks
  HS256, HS384 or HS512 according to the key length, so a longer secret
  automatically yields a stronger algorithm). The secret has **no default**:
  startup fails with a clear error if it is missing or shorter than 32 bytes
  (256 bits).
- Claims: `sub` (user id), `username`, `role`, `tv` (token version), `jti`,
  `iss`, `iat`, `exp`. Default lifetime 30 minutes
  (`ZENO_JWT_EXPIRATION_MINUTES`).
- Every request re-verifies signature, issuer and expiry, then reloads the user
  from the database: deleted accounts, changed roles and password changes take
  effect immediately. The `jti` is checked against the revocation store.
- Tokens travel only in the `Authorization: Bearer ...` header; the API never
  sets cookies.

### Logout and password change

- Logout revokes the presented token's `jti` until its natural expiry
  (`TokenRevocationStore`; in-memory implementation for this single-node
  project, swappable for Redis behind the interface).
- Changing the password increments `users.token_version`, invalidating every
  token issued before the change.

### Authorization and IDOR prevention

- All `/api/**` endpoints require authentication except `POST /api/auth/register`
  and `POST /api/auth/login`; `/api/admin/**` requires `ROLE_ADMIN` (URL rule and
  `@PreAuthorize("hasRole('ADMIN')")`); any other path is denied by default.
- The authenticated identity is an `AuthPrincipal` resolved from the verified
  token. Controllers take the user id from this principal, never from request
  bodies or query parameters.
- Owner-scoped data access uses repository queries such as `findByIdAndUserId`,
  so another user's resource is simply "not found".

### CSRF and CORS

- Stateless bearer-token authentication with no cookies means browsers do not
  automatically attach credentials to cross-site requests; CSRF does not apply.
- Spring Security's CSRF filter is therefore disabled for this stateless API,
  and `RestAuthenticationEntryPoint` / `RestAccessDeniedHandler` return JSON
  envelopes instead of login redirects.
- CORS allows only origins listed in `ZENO_CORS_ALLOWED_ORIGINS`, only
  `GET, POST, PUT, DELETE, OPTIONS`, only the `Authorization`, `Content-Type` and
  `Accept` headers, with credentials disabled and a one-hour preflight cache.
  Requests from other origins are rejected with `403`.

### Rate limiting

- In-memory sliding-window limiter keyed by client IP:
  - `POST /api/auth/register`, `POST /api/auth/login`,
    `PUT /api/auth/change-password`: `ZENO_RATE_LIMIT_AUTH_PER_MINUTE`
    (default 10 per minute, shared bucket).
  - `POST /api/websites/upload`: `ZENO_RATE_LIMIT_UPLOAD_PER_MINUTE` (default 5
    per minute, separate bucket).
- Rejections return `429` with a `Retry-After` header and the standard error
  envelope (`RATE_LIMIT_EXCEEDED`); the event is written to the audit log. The
  filter runs before JWT parsing and database work.
- Only the transport-level remote address is used. `X-Forwarded-For` is not
  trusted because clients can forge it; behind a reverse proxy, configure
  Spring's forward-header strategy so the remote address is the real client IP.
- Set `ZENO_RATE_LIMIT_ENABLED=false` only for isolated local testing.

### Input validation and safe errors

- Bean Validation on every request DTO plus custom `@ValidUsername` and
  `@ValidPassword` validators.
- `GlobalExceptionHandler` maps known failures to fixed codes and messages.
  Unexpected exceptions are logged with stack traces server-side, while clients
  receive a generic `500 INTERNAL_ERROR`. Malformed JSON, unknown paths, wrong
  methods and unsupported media types also return safe envelopes.
- Usernames/emails are normalised (trimmed, lowercased) before storage and
  uniqueness checks are case-insensitive.

### Login hardening

- Wrong password and unknown account return the same `401 INVALID_CREDENTIALS`
  message.
- Spring Security's `DaoAuthenticationProvider` performs password matching with
  a dummy hash for unknown accounts, reducing timing differences.
- Infrastructure failures during authentication surface as generic `500`
  errors instead of being misreported as bad credentials.

### Audit logging

A dedicated `AUDIT` logger records structured `key=value` events:

- `REGISTER` success/failure (including duplicate username/email),
- `LOGIN` success/failure,
- `LOGOUT`,
- `PASSWORD_CHANGE` success/failure (never the passwords themselves),
- `RATE_LIMIT` rejections,
- `ADMIN_USERS_LIST`,
- `WEBSITE_UPDATE`, `WEBSITE_DELETE` (actor id, target website id),
- `UPLOAD_START` (accepted, actor id, website id, deployment id),
- `DEPLOYMENT` `PUBLISHED` / `FAILED` (actor id, website id, deployment id,
  version or safe failure reason),
- `DEPLOYMENT_STATUS` transitions (`from` / `to` status).

Each line includes actor id/username where known and the client IP (pipeline
events run asynchronously and carry `ip=-`). Free-text values are stripped of
control characters and truncated to prevent log injection. Passwords, password
hashes, JWT strings and storage paths are never logged. The public hosting
endpoint does not write an audit line per request; rejected hosting requests
simply receive a plain 404.

### Secrets management

- All secrets come from environment variables (or the git-ignored local `.env`).
- `.env.example` contains placeholders only. Real `.env` files are ignored by
  Git (verified with `git check-ignore`).
- The application connects to MySQL with a least-privilege `zeno` user scoped to
  `zeno_db.*`; root credentials are never used or stored by the app.

## Website management and ownership (Phase 4)

- Every website lookup in `WebsiteService` uses owner-scoped repository queries
  (`findByIdAndUserId`, `findByUserIdAndProjectSlug`, ...). A website that
  exists but belongs to another account returns the same `404 NOT_FOUND` as a
  missing one, so ids of other users' websites cannot be probed (IDOR).
- Listing is always filtered by the authenticated user id;
  `WebsiteSpecifications` escapes `%` and `_` in search terms so a search cannot
  become a wildcard dump, and the sort field comes from a whitelist (never
  concatenated into a query). Page size is clamped to 50.
- `UpdateWebsiteRequest` is validated with Bean Validation (name 2-80, slug
  pattern `^[A-Za-z0-9][A-Za-z0-9-]{1,58}[A-Za-z0-9]$`, description <= 500) and
  slug uniqueness is enforced per owner (`409 SLUG_TAKEN`). Changing a slug
  moves the storage tree; if moving fails the database transaction rolls back.
- Deleting a website removes its deployment rows in the same transaction and
  the storage tree only after the transaction commits (`afterCommit`), so a
  rolled-back deletion never leaves orphaned files or vice versa.
- Response DTOs are records that never expose `storagePath`, `userId` or other
  internal fields. `application.yml` sets `spring.jackson.default-property-inclusion: non_null`.

## Upload intake (Phase 5)

- `POST /api/websites/upload` requires authentication and is rate limited by
  the `upload` bucket (default 5/min per IP).
- Metadata is validated on the server (`UploadService.validate`) independently
  of client checks: `.zip` filename, non-empty file, project name 2-80
  characters, optional slug pattern, description <= 500 characters. Redeploys
  ignore metadata and require `websiteId` to belong to the caller
  (`findForUpdate(websiteId, principalId)`), so a user cannot redeploy another
  user's website.
- Slugs are either supplied (checked for per-owner uniqueness) or generated
  from the project name (ASCII-folded, lowercased, `[a-z0-9-]`, 3-60 chars) with
  `-2`, `-3`, ... suffixes on collision, and a random suffix fallback.
- Concurrency: the website row is locked (`PESSIMISTIC_WRITE`) and an
  in-progress deployment check rejects a second concurrent upload for the same
  website with `409 DEPLOYMENT_IN_PROGRESS`. Version numbers come from
  `max(version) + 1` inside the same transaction, backed by the
  `(website_id, deployment_version)` unique constraint.
- The multipart limits are configured in `application.yml`
  (`ZENO_MAX_UPLOAD_SIZE` 10 MB, `ZENO_MAX_UPLOAD_REQUEST_SIZE` 12 MB) and
  enforced again while streaming the file to staging: the byte counter throws
  `413 PAYLOAD_TOO_LARGE` as soon as the limit is crossed, and oversized
  multipart requests (`MaxUploadSizeExceededException`) map to the same safe
  error code. An empty stream returns `400 INVALID_UPLOAD`.
- The archive is written to a server-named `tmp/upload-<uuid>/archive.zip`
  directory (never to a client-supplied name or path). Errors during storage
  delete that directory immediately.
- The asynchronous pipeline is dispatched only after the upload transaction
  commits (`TransactionSynchronization.afterCommit`), so the worker never sees
  uncommitted rows. If the executor rejects the task (queue full), the
  deployment is marked `FAILED` with a safe message and the staging directory
  is deleted. The executor is bounded (core 2, max 4, queue 50,
  `AsyncConfig`) so uploads cannot exhaust server threads or memory.

## Archive validation and safe extraction (Phases 5-6)

Both passes (`ArchiveValidator`, `SafeZipExtractor`) open the archive with
Commons Compress `ZipFile`, which reads the **central directory**. Local file
headers inside an archive can lie about sizes and Unix modes; the central
directory is authoritative. Every rule lives in `ArchiveRules` so validation
and extraction cannot drift apart.

| Threat | Control |
| ------ | ------- |
| Zip Slip / path traversal | Entry names rejected if absolute, containing `\`, `:`, drive letters, empty/`.`/`..` segments, control characters, `*?"<>|`, trailing dot/space, reserved Windows device names (CON, NUL, COM1, ...), path > 300 chars or segment > 200 chars. Resolution is repeated at extraction with `root.resolve(relative).normalize()` plus `startsWith(root)`. |
| ZIP bomb | Declared uncompressed size sum is checked against `ZENO_MAX_EXTRACTED_SIZE` (default 50 MB) during validation; the real inflated byte count is counted while streaming each entry in validation and again during extraction; entry count capped at `ZENO_MAX_FILE_COUNT` (default 500). Encrypted or unsupported-compression entries are rejected. |
| Deep nesting / nested archives | Path depth limited to `ZENO_MAX_ARCHIVE_DEPTH` (default 10) `/`-separated segments; nested archive extensions (`.zip`, `.tar`, `.gz`, `.tgz`, `.bz2`, `.xz`, `.7z`, `.rar`, `.jar`, `.war`, `.iso`, `.cab`, ...) rejected outright. |
| Symlinks / special files | Entries with Unix symlink mode bits are rejected; extraction writes regular files only and verifies the result with `NOFOLLOW_LINKS`. |
| Executables / server-side scripts | Allow-list of static web extensions (`html`, `css`, `js`, `mjs`, `json`, images, fonts, media, `pdf`, `wasm`, text formats, ...). Explicit rejections for archive and executable/script extensions (`.exe`, `.dll`, `.bat`, `.ps1`, `.sh`, `.php`, `.jsp`, `.asp`, `.py`, `.rb`, `.class`, ...). Files without an extension are rejected. |
| Disguised executables | Magic bytes of every file are checked: `MZ` (PE), `\x7fELF`, Mach-O and Java class cafebabe/feedface/feedfacf variants, and `#!` shebang scripts are rejected regardless of extension. |
| Overwrites / collisions | Validation rejects duplicate and case/prefix-conflicting paths; extraction uses `CREATE_NEW` (never overwrites) and a fresh `tmp/extract-<uuid>` directory; a collision aborts the deployment. |
| Junk entries | `__MACOSX/` entries, `.DS_Store`, `Thumbs.db` and `desktop.ini` are ignored (neither extracted nor counted). |
| Missing entry point | Both passes require a regular `index.html` (case-insensitive) at the archive root; its stored name becomes `entryFile`. |
| Safe error messages | Archive-provided names in messages go through `ArchiveRules.displayName` (control characters replaced, truncated to 80 chars). Unexpected errors are logged server-side and replaced by a generic user-facing message. No filesystem paths are returned. |

Extraction (`SafeZipExtractor`) re-applies name, count, size, symlink and
`CREATE_NEW` checks while streaming into staging and enforces the total size
limit with a running counter; a second root `index.html` check verifies the
result on disk. Nothing from the archive is ever executed.

## Storage and deployment pipeline security (Phase 6)

- `StorageService` confines every operation to the configured storage root:
  `websiteRoot`, `releaseDirectory`, `resolveStoragePath` and
  `toRelativeStoragePath` verify that the normalized path stays under the root;
  `deleteRecursively` refuses to delete anything outside the storage or staging
  roots and does not follow symlinks. Usernames and slugs are validated as safe
  single path segments (`requireSafeSegment`).
- The database stores only the **relative** release path
  (`<username>/<slug>/releases/v<version>`), never an absolute path.
- Releases are immutable and versioned. `StorageService.placeRelease` moves the
  verified extraction directory into place with an atomic rename (falling back
  to copy + delete across filesystems). If a stale directory already occupies
  the release path it is first renamed into `tmp/trash-<uuid>` in one operation
  and deleted with retries on a best-effort basis; leftover trash is removed by
  `cleanStaging()` at startup. This keeps a slow antivirus scan or Windows file
  lock from blocking or corrupting a publish.
- `DeploymentStateService` performs each state transition in its own short
  transaction (no database transaction is held during ZIP or filesystem work).
  `complete()` writes metadata, status `PUBLISHED` and the website's
  `storage_path` pointer in one transaction; `markFailed()` uses
  `REQUIRES_NEW` so a failure is recorded even when called from a failing
  transaction. The previous release stays live on a failed re-deployment.
- Staging directories (`tmp/upload-*`, `tmp/extract-*`) and any un-published
  release directory are removed in `finally`; cleanup failures are logged, not
  thrown.
- On startup `DeploymentRecovery` marks non-terminal deployments
  (`UPLOADING`, `VALIDATING`, `EXTRACTING`, `DEPLOYING`) as `FAILED` with a
  safe message and cleans the staging area, so a crash cannot leave a
  deployment stuck in progress forever.

## Static hosting (Phase 7)

- `HostingController` is the only code that reads uploaded content. Spring's
  default static resource handling is never wired to the storage directory, and
  `SecurityConfig` permits only `GET /sites/**` without authentication; every
  other method or path falls under the deny-by-default rules.
- `HostingService.resolve` serves a website only when its `storage_path` points
  to a real release directory. Unpublished websites, unknown users/slugs,
  missing files and rejected paths all return a plain empty `404` with no
  details about why.
- Request paths are validated segment by segment: no empty, `.` or `..`
  segments, no backslashes, colons or control characters, maximum 1024
  characters. The resolved path must stay inside the release directory, the
  target must be a regular file (`NOFOLLOW_LINKS`), and a final `toRealPath()`
  confinement check ensures no symbolic link escapes the release. Spring
  Security's `StrictHttpFirewall` additionally rejects encoded slashes,
  backslashes, semicolons, `%2e`/`%2f` traversal and other hostile URLs before
  they reach the controller (`HostingIntegrationTest`).
- Directory requests map only to the site's `entryFile` (release root) or a
  case-insensitive `index.html` directly inside that directory. There is no
  SPA fallback and no directory listing.
- Content types come from an explicit allow-list (`HostingService.CONTENT_TYPES`)
  with `application/octet-stream` as fallback; nothing is inferred from the
  client or from sniffing. Unknown extensions were already rejected at upload
  time.
- Hardening headers are written directly on the servlet response (replacing
  Spring Security's defaults): `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: no-referrer`, `X-Frame-Options: DENY`, configurable
  `Content-Security-Policy` (`ZENO_HOSTED_CSP`), `Cross-Origin-Resource-Policy:
  same-origin`, `Permissions-Policy: camera=(), microphone=(), geolocation=()`
  and `Cache-Control: no-cache`.
- The default CSP is restrictive (`default-src 'self'; script-src 'self'
  'unsafe-inline'; ...; object-src 'none'; base-uri 'self'; form-action 'self';
  frame-ancestors 'none'`). `'unsafe-inline'` for scripts/styles keeps ordinary
  static sites working; tighten `ZENO_HOSTED_CSP` or host sites on a separate
  origin for stronger isolation.
- **Production origin isolation (deployment requirement, not enabled
  locally):** serve `/sites/**` from a different origin than the dashboard and
  API (for example `https://sites.example.com` behind a reverse proxy or a
  dedicated hostname) so uploaded HTML/JS runs in its own origin and cannot
  read the dashboard's `localStorage` token or call the API with the user's
  credentials. Because the API uses bearer tokens in a header (no cookies) and
  CORS allows only the configured dashboard origin, hosted pages cannot make
  credentialed API calls even on the same host; origin separation adds defense
  in depth.
- Hosted files are only read and streamed; the backend never executes anything
  from a release.

## Frontend security (Phases 8-10)

- The JWT is stored in `localStorage` under `zeno.token` and attached as
  `Authorization: Bearer ...` by the Axios request interceptor; no cookies are
  used. Trade-off: readable by injected scripts in the dashboard origin, which
  is mitigated by React's auto-escaping (no `dangerouslySetInnerHTML` or
  `innerHTML` anywhere), never embedding hosted sites in the app origin, a
  restrictive CSP on hosted content, and short-lived tokens (default 30
  minutes).
- A 401 on any authenticated request clears stored credentials and the
  in-memory session, and the router redirects to `/login` with an expired
  notice. On password change the session is cleared deliberately because the
  backend revokes all existing tokens (`token_version`).
- Hosted sites are opened only as external links with
  `target="_blank" rel="noopener noreferrer"` (`WebsiteTable`,
  `WebsiteDetailsPage`, `UploadWebsitePage`), never in an iframe or embedded
  view.
- All user-controlled and server-provided text (project names, descriptions,
  error messages) is rendered through React text nodes, so it is escaped.
  Archive error messages are shown as plain text.
- Client-side validation mirrors backend rules for UX only; the server always
  re-validates. Pagination/search/sort parameters sent to the API are whitelisted
  or encoded (`encodeURIComponent` for ids).
- Unexpected API failures show generic, safe messages; raw error objects,
  stack traces or internal paths from the server are never displayed.

## Verification

Security controls are covered by automated tests (see `docs/TESTING.md`):
IDOR/ownership tests (`WebsiteControllerIntegrationTest`,
`UploadControllerIntegrationTest`, `HostingIntegrationTest`), ZIP Slip / bomb /
symlink / executable / magic-byte tests (`ArchiveValidatorTest`,
`SafeZipExtractorTest`), storage confinement and cleanup tests
(`StorageServiceTest`), hosting header/CSP/traversal tests
(`HostingIntegrationTest`, `HostingCspOverrideIntegrationTest`), rate-limit and
JWT tests (`RateLimitIntegrationTest`, `RateLimitServiceTest`, `JwtServiceTest`,
`AuthControllerIntegrationTest`) and frontend session/redirect tests (`App.test.jsx`,
`services/api.test.js`).

## Operational recommendations

- Use a long random `ZENO_JWT_SECRET` (for example `openssl rand -base64 48`).
- Serve the API and hosted sites over HTTPS in production and restrict
  `ZENO_CORS_ALLOWED_ORIGINS` to the exact frontend origin(s).
- Replace the in-memory token revocation store and rate limiter with shared
  stores if you run more than one backend instance.
- Change any weak database administrator passwords; the application never needs
  MySQL root access.
