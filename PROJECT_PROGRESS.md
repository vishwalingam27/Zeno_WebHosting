# Project Zeno - Development Progress

> Updated at the end of every phase. A phase is only ticked when its code
> compiles and its tests pass.

## Phase status

| Phase | Scope | Status |
| ----- | ----- | ------ |
| 1 | Project initialization and dependency setup | ✅ Complete |
| 2 | MySQL database design and entity implementation | ✅ Complete |
| 3 | Registration, login, JWT and Spring Security | ✅ Complete |
| 4 | Website management APIs | ✅ Complete |
| 5 | ZIP upload and validation engine | ✅ Complete |
| 6 | Secure ZIP extraction and storage | ✅ Complete |
| 7 | Static website hosting engine | ✅ Complete |
| 8 | React frontend and reusable UI components | ✅ Complete |
| 9 | Dashboard and website management integration | ✅ Complete |
| 10 | Deployment status and error handling | ✅ Complete |
| 11 | Security testing and automated tests | ✅ Complete |
| 12 | Documentation and local deployment | ✅ Complete |

---

## Phase 1 - Project initialization and dependency setup ✅

- [x] Inspect the workspace and installed toolchain
- [x] Create separate `backend/` (Maven) and `frontend/` (Vite) projects
- [x] Create root `.gitignore`, `.env.example`, `README.md`, `PROJECT_PROGRESS.md`
- [x] Write `docs/ARCHITECTURE.md`
- [x] Backend: Spring Boot 3.5.16 parent, Java 21 target (built with `--release 21`)
- [x] Backend dependencies: Web, Security, Data JPA, Validation, MySQL driver, Flyway (core + MySQL), JJWT 0.13.0, Test, Security Test, H2 (test)
- [x] Backend: env-driven `application.yml`, H2 test profile, package skeleton with `package-info.java`
- [x] Backend: `ZenoApplication` and context-load smoke test
- [x] Frontend: Vite + React, Tailwind CSS, React Router, Axios, React Hook Form, Lucide React
- [x] Frontend: Vitest + Testing Library smoke test, ESLint configuration
- [x] Frontend: source folder skeleton (`components`, `pages`, `layouts`, `services`, `hooks`, `context`, `routes`, `utils`, `assets`)
- [x] Verify: `mvn test` passes (1 test, 0 failures)
- [x] Verify: `npm run build` and `npm test` pass
- [x] Approval received to start Phase 2

### Environment notes

- Machine has JDK 25 (no JDK 21 installed). The build targets Java 21 via
  `maven.compiler.release=21`, so the bytecode stays Java 21 compatible while
  using the installed JDK. Install JDK 21 later with no code changes needed.
- MySQL 8.4.8 is running locally on port 3306. A dedicated `zeno_db` database
  and a least-privilege `zeno` user (scoped to `zeno_db.*`) were created in
  Phase 2. Local credentials live only in the git-ignored root `.env`, which
  the backend imports automatically via `spring.config.import`
  (`optional:file:../.env[.properties]`).

---

## Phase 2 - MySQL database design and entity implementation ✅

- [x] Flyway migration `V1__init_schema.sql` (users, websites, deployments, constraints, indexes)
- [x] Enums: `UserRole`, `DeploymentStatus` (with `isTerminal()` helper)
- [x] Entities: `User`, `Website`, `Deployment` (identity-based equals/hashCode, JPA lifecycle timestamps)
- [x] Repositories with ownership-aware queries (`UserRepository`, `WebsiteRepository`, `DeploymentRepository`)
- [x] `application.yml` imports an optional git-ignored `.env` for local development
- [x] `ddl-auto: validate` verified against MySQL 8.4 (Flyway applied V1, app started)
- [x] Tests: 19 passing (context 1, users 4, websites 5, deployments 9)
- [x] `docs/DATABASE.md` written
- [x] MySQL schema inspected: 3 tables + `flyway_schema_history`, all unique keys, indexes, FK and CHECK constraints present
- [x] Approval received to start Phase 3 (user also confirmed no Git commits are needed)

### Notes for Phase 3

- Foreign keys are `RESTRICT` (no DB-level cascade) so H2 tests and MySQL behave
  identically; deleting a website will explicitly delete its deployments first
  in one transaction (`DeploymentRepository.deleteAllByWebsiteId`).
- Flyway 11.7.2 (Boot-managed) logs a harmless warning that MySQL 8.4 is newer
  than its tested range (8.1); the migration applied successfully.

## Phase 3 - Registration, login, JWT and Spring Security ✅

- [x] Flyway `V2__add_user_token_version.sql` + `User.tokenVersion` (invalidate all JWTs on password change)
- [x] Typed configuration properties: `JwtProperties` (secret >= 32 bytes, fails fast), `SecurityProperties` (BCrypt strength), `CorsProperties`, `RateLimitProperties`
- [x] DTOs and Bean Validation: `RegisterRequest`, `LoginRequest`, `AuthResponse`, `UserResponse`, `ChangePasswordRequest`, custom `@ValidUsername` and `@ValidPassword`
- [x] Consistent envelopes: `ApiResponse`, `ErrorResponse`, `PageResponse`; `GlobalExceptionHandler` with safe error codes (validation, auth, 404, 405, 409, 413, 415, 429, 500)
- [x] JWT service (JJWT 0.13.0, HS256, claims `sub/username/role/tv/jti/iss/iat/exp`) with unit tests
- [x] BCrypt password hashing (default strength 12, configurable), `DatabaseUserDetailsService` (username or email login)
- [x] Stateless `SecurityConfig`: CORS allow-list, JSON 401/403 handlers, `/api/admin/**` ADMIN-only, everything else denied by default
- [x] `JwtAuthenticationFilter`: signature/issuer/expiry check, DB user reload, role freshness, `tv` check, revocation check
- [x] Logout with per-token `jti` revocation store (`InMemoryTokenRevocationStore` behind `TokenRevocationStore` interface)
- [x] Rate limiting filter: shared "auth" bucket for register/login/change-password, "upload" bucket for future upload endpoint; 429 + `Retry-After`
- [x] Audit logging (`AUDIT` logger) for register, login, logout, password change, rate-limit hits, admin listing, with log-injection protection
- [x] Endpoints: `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me`, `PUT /api/auth/change-password`, `GET /api/admin/users`
- [x] Tests: 62 passing (43 new: 15 auth integration, 1 rate-limit integration, 9 JWT, 4 rate limiter, 3 revocation store, 3 JWT properties, 2 audit, 6 validators)
- [x] Live MySQL verification: Flyway applied V2, app started (`ddl-auto: validate`), 20/20 HTTP E2E checks passed, BCrypt `$2a$12$` hash and `token_version` increment verified in DB, audit lines verified
- [x] Docs: `docs/API.md`, `docs/SECURITY.md`, `docs/DATABASE.md` and `docs/ARCHITECTURE.md` updated
- [x] Approval received to start Phase 4

### Notes for Phase 4

- `AuthPrincipal` (from `@AuthenticationPrincipal`) is the only source of the
  caller's identity; Phase 4 controllers/services must take the owner id from it.
- Successful responses use `ApiResponse.ok(...)`, paginated data uses
  `PageResponse.from(page, mapper)`, and errors are thrown as `ApiException`
  subclasses (`BadRequestException`, `ConflictException`, `UnauthorizedException`;
  a `NotFoundException` will be added in Phase 4) or mapped by
  `GlobalExceptionHandler`.
- On the live server, auth rate limiting is per IP across register/login/change-password
  (default 10/min); scripts that run many auth requests will receive 429 with
  `Retry-After` by design. Tests disable it except `RateLimitIntegrationTest`.
- `ZENO_BCRYPT_STRENGTH` was added to `.env.example` (default 12). The local
  `.env` does not need it; the default `$2a$12$` hash was verified live.
- End-to-end verification users were deleted from `zeno_db` afterwards; the
  database has no application data.

## Phase 4 - Website management APIs ✅

- [x] `StorageService` with confined storage layout `<root>/<username>/<slug>/releases/v<version>` + unit tests
- [x] `WebsiteSpecifications`: owner-scoped listing, escaped LIKE search (name/slug/description), status filter, sort whitelist (name/slug/status/createdAt/updatedAt, id tiebreaker), clamped pagination
- [x] `GET /api/websites` (page, size, search, status, sort), `GET/PUT/DELETE /api/websites/{id}`
- [x] `GET /api/websites/{id}/deployments` (with `active` flag for the latest published release) and `GET /api/websites/{id}/status` (latest status, active version, live flag)
- [x] `GET /api/dashboard` (total/published/failed/in-progress counts + 5 recent deployments)
- [x] Ownership enforced from the authenticated principal on every lookup; IDOR attempts return 404 `NOT_FOUND`
- [x] Slug uniqueness per owner (409 `SLUG_TAKEN` with `fieldErrors.projectSlug`); slug rename moves the storage tree and rolls the move back if the DB save fails
- [x] Website deletion removes deployments and storage tree only after the DB transaction commits
- [x] New error codes: `SLUG_TAKEN`, `INVALID_UPLOAD`, `UNSUPPORTED_ARCHIVE`, `DEPLOYMENT_IN_PROGRESS`
- [x] Audit events for website update/delete and deployment status changes
- [x] Tests: 14 new (7 website integration, 7 storage service); 76 total green at phase end
- [x] Approval received for all remaining phases (4-12) without per-phase approval pauses and without Git commits

### Notes for Phase 5

- `findForUpdate` (pessimistic write lock on the website row) plus an
  `existsByWebsiteIdAndStatusIn` check prevents concurrent deployments of the
  same website (409 `DEPLOYMENT_IN_PROGRESS`).
- No secrets or storage paths are exposed in `WebsiteResponse`/`DeploymentResponse`.

## Phase 5 - ZIP upload and validation engine ✅

- [x] `POST /api/websites/upload` (multipart: `file`, plus `projectName`, `projectSlug`, `description` for new websites or `websiteId` for redeploys) -> `202 Accepted` with `UploadResponse`
- [x] Metadata validation (name 2-80, slug pattern, description <= 500, `.zip` filename, non-empty file), auto-generated slug from project name with `-2`, `-3` suffixes, explicit duplicate slug -> 409 `SLUG_TAKEN`
- [x] Upload size limit (413 `PAYLOAD_TOO_LARGE`, enforced while streaming to staging) and multipart error mapping (400 `INVALID_UPLOAD`)
- [x] New version numbers from `max(version) + 1`; redeploy ignores metadata fields
- [x] `ArchiveRules`: path safety (absolute, drive letters, backslashes, traversal, control chars, reserved device names, length/depth), extension allow-list, archive/executable block-list, magic-byte detection (PE/ELF/Mach-O/Java class/shebang)
- [x] `ArchiveValidator`: central-directory based inspection (real unix modes/sizes), symlink/special-file rejection, junk skipping (`__MACOSX`, `.DS_Store`, `Thumbs.db`, `desktop.ini`), duplicate/conflicting path detection, declared and actual inflated size limits, entry-count limit, root `index.html` requirement
- [x] Tests: `ArchiveRules`/`ArchiveValidator` 13 tests, upload integration 8 tests
- [x] Approval for Phases 4-12 already received (no Git commits)

## Phase 6 - Secure ZIP extraction and storage ✅

- [x] `SafeZipExtractor`: second pass re-validates every entry, confines paths to the target directory, `CREATE_NEW` (no overwrite, no duplicates/prefix conflicts), running byte/file limits, symlink and post-extraction root `index.html` checks
- [x] `StorageService.placeRelease` (atomic move from staging to release directory with fallback and stale-release quarantine/retry), `cleanStaging`, retrying `deleteRecursively`
- [x] Async pipeline: `AsyncConfig` bounded `deploymentExecutor`, `DeploymentPipeline` (`VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED/FAILED`), `DeploymentStateService` with per-transition transactions and `REQUIRES_NEW` failure handling, no DB transaction held during file I/O
- [x] Cleanup of upload/extraction/failed release directories in `finally`; staging directory removal verified in tests
- [x] Startup recovery (`DeploymentRecovery`): interrupted deployments marked `FAILED` with a safe message and staging area cleaned
- [x] Transaction-safe dispatch: pipeline starts only after the upload transaction commits (including executor rejection -> `FAILED`)
- [x] Audit events: upload started/published/failed, status transitions
- [x] Tests: `SafeZipExtractorTest` 7, `StorageServiceTest` +3, upload pipeline integration (including failed redeploy keeps old release live, recovery, rate-limit bucket); full suite 115 green
- [x] Approval for Phases 4-12 already received (no Git commits)

## Phase 7 - Static website hosting engine ✅

- [x] `HostingProperties` (`app.hosting.csp` / `ZENO_HOSTED_CSP`, default restrictive CSP)
- [x] `HostingService.resolve`: only websites with a published release (`storagePath` set) are served; failed re-deploys keep the previous release live; strict segment validation (no `.`/`..`/empty segments, backslashes, colons, control chars); confinement check against the real release path with `NOFOLLOW_LINKS`; directory requests map to the entry file / `index.html`; explicit MIME allow-list with `application/octet-stream` fallback
- [x] `HostingController`: `GET /sites/{username}/{slug}` -> 302 to trailing slash; `GET /sites/{username}/{slug}/{*path}` streams files with `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `X-Frame-Options: DENY`, configurable `Content-Security-Policy`, `Cross-Origin-Resource-Policy: same-origin`, `Permissions-Policy`, `Cache-Control: no-cache`; plain empty 404 for missing/unpublished sites
- [x] `SecurityConfig` already permits only `GET /sites/**`
- [x] Tests: `HostingIntegrationTest` 6 (full upload-to-hosting E2E, content types, nested paths, spaces/non-ASCII filenames, directory indexes, 404 cases, failed redeploy, deletion, traversal/firewall hostile URLs, service-level confinement) + `HostingCspOverrideIntegrationTest` 1; full suite 115 green
- [x] Approval for Phases 4-12 already received (no Git commits)

### Notes for Phase 8

- Backend API contract is final; frontend consumes the envelopes documented in
  `docs/API.md` (website, dashboard, upload, deployment and status responses).
- Hosted site URLs are returned as `/sites/<username>/<slug>/`; the frontend
  opens them with `noopener,noreferrer` in a new tab (never embedded).

## Phase 8 - React frontend and reusable UI components ✅

- [x] Design system in `index.css` (Tailwind CSS 4 via `@tailwindcss/vite`): yellow &amp; black theme — charcoal surfaces (`#141414`) on a black canvas (`#0a0a0a`), near-white ink (`#fafafa`), muted warm-gold text, yellow accent (`#facc15`) with black button text, warm hairline borders (`#2b2a21`), dark-tuned status colours, soft 8-10px radii, system sans stack, Lucide icons
- [x] Reusable UI primitives (`src/components/ui/`): `Alert`, `Badge`, `Button` (variants/sizes/loading/icon), `Card`, `ConfirmDialog`, `EmptyState`, `Input`, `Logo`, `Modal`, `Pagination`, `Select`, `Skeleton`, `Spinner`, `StatusBadge`, `Textarea`, `TextField`
- [x] Domain components (`src/components/common/`): `ActivityFeed`, `DeploymentTimeline`, `FileDropzone`, `PageHeader`, `StatCard`, `WebsiteTable`
- [x] Layouts: `PublicLayout` (landing), `AuthLayout` (login/register), `AppLayout` (sidebar, topbar, user menu, mobile drawer with `openForPath === location.pathname`)
- [x] Contexts: `AuthContext` (`AuthProvider`, session restore via `/api/auth/me`, `clearSession`, `sessionExpired`) and `ToastContext` (`ToastProvider`); context objects split into `auth-context.js` / `toast-context.js` to avoid case-insensitive filename collisions on Windows
- [x] Hooks: `useAuth`, `useToast`, `useCopyToClipboard`, `usePolling(callback, { enabled, intervalMs, immediate })`
- [x] Services: Axios instance (`api.js`) with token request interceptor, 401 response handling, field-error/rate-limit/network error mapping; `authService.js`, `websiteService.js` (ids encoded with `encodeURIComponent`)
- [x] Utils: `constants.js` (routes, limits, status metadata, polling intervals), `format.js` (slugify, bytes/date/relative time, `hostedUrl`), `validators.js` (client mirrors of backend rules)
- [x] Routing: `AppRoutes`, `ProtectedRoute` (redirects to `/login` with original location + expired reason), `GuestRoute` (returns signed-in users to `from` or `/dashboard`), `ScrollToTop`
- [x] Pages implemented: `LandingPage`, `LoginPage`, `RegisterPage`, `NotFoundPage` (plus authenticated pages wired in Phase 9)
- [x] Tests: Vitest + Testing Library (`jsdom`) setup (`src/test/setup.js`, `src/test/utils.jsx`), initial suites for utils, services, layouts, landing/auth pages
- [x] Verify: `npm run build` and `npm test` pass; ESLint clean

### Notes for Phase 9

- All API calls go through `services/` modules; pages never call Axios directly.
- Auth session is stored under `zeno.token` / `zeno.user` in `localStorage`;
  hosted URLs are opened externally with `noopener,noreferrer`.

## Phase 9 - Dashboard and website management integration ✅

- [x] `DashboardPage`: summary stat cards (total/published/failed/in-progress), quick actions, recent deployments activity feed, first-run onboarding state, error state with retry, manual refresh
- [x] `UploadWebsitePage` (new website flow): project name/slug/description form, auto-slug from name, drag-and-drop or browse ZIP with local validation (`.zip`, 10 MB), upload progress, pipeline tracking and result view; form mapped from server `fieldErrors` and rate-limit retry delay
- [x] `MyWebsitesPage`: paginated table/cards with search (debounced), status filter, sort options, hosted link, actions; first-run empty state, filtered-empty state, delete confirmation dialog, error alert with retry
- [x] `WebsiteDetailsPage`: overview with hosted URL copy button, status, active release, metadata, deployment history timeline (`active` flag), edit dialog (name/slug/description with validation and `SLUG_TAKEN` handling), delete confirmation returning to the list, not-found and retry states
- [x] `ProfileSettingsPage`: account summary (username, full name, email, role, member since), password change form with live checklist and server field errors; success clears session and redirects to `/login` with "password changed" notice; sign-out action
- [x] `LoginPage` / `RegisterPage` wired to `authService`: username-or-email login, live password checklist, server field conflicts (`USERNAME_TAKEN`, `EMAIL_TAKEN`), expired-session and password-changed notices, safe return to originally requested protected route
- [x] Logout via API (`POST /api/auth/logout`) then local session clear; navigation reflects auth state
- [x] Verify: frontend test suites for all pages/layout/routing pass; lint clean

## Phase 10 - Deployment status and error handling ✅

- [x] Async deployment UX: after upload (`202 Accepted`), `UploadWebsitePage` polls `GET /api/websites/{id}/status` with `usePolling` and renders real backend statuses (`UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED/FAILED`)
- [x] Redeploy flow: Website Details "New deployment" links to `/upload?websiteId=<id>`; the upload page loads the target website, reuses the existing pipeline, warns/disables when a deployment is in progress, and explains missing targets
- [x] Failed deployment UX: safe backend `errorMessage` shown as plain text; retry upload offered; failed redeploy keeps previous release live and the UI shows the live version alongside the failed latest deployment
- [x] Website Details polls status/deployments while a deployment is in progress and stops once terminal; polling errors are surfaced as failed/error states without infinite loops (`usePolling` stops on `false`/throw)
- [x] Session expiry handling: Axios 401 interceptor + startup `/api/auth/me` 401 clear storage, set `sessionExpired`, and `ProtectedRoute` redirects to `/login` with an expired notice; `GuestRoute` returns users to their intended page
- [x] Loading, empty, error and retry states across dashboard, lists, details and upload; toasts for actions; `ConfirmDialog` for destructive delete
- [x] Accessibility/usability polish: labelled form controls, error text tied to fields via `aria-describedby`/`aria-invalid`, keyboard-usable modal/drawer, focus-visible rings, `aria-live` status regions
- [x] Tests: 13 files / 83 tests passing (App routing/session, AppLayout, all 8 page suites incl. upload polling/redeploy/failed redeploy, api, format, validators)
- [x] Verify: `npm test` 83/83, `npm run lint` 0 problems, `npm run build` succeeds (`dist/assets/index-*.js` ~467 kB, gzip ~146 kB)
- [x] Test-infra fix: backend test storage roots moved from `backend/target/test-storage` to `${java.io.tmpdir}/zeno-test-storage/{sites,tmp}` because OneDrive briefly locked directories under the synced workspace; full backend suite 115/115 green afterwards

## Phase 11 - Security testing and automated tests ✅

- [x] Security review pass over auth/JWT/revocation/rate limiting/admin/upload/storage/hosting code paths (ownership always from `AuthPrincipal`; no stack traces or storage paths leaked; safe error messages; hosted headers; untrusted `X-Forwarded-For` not used for rate limiting)
- [x] JWT algorithm documentation corrected: HMAC-SHA via JJWT `Keys.hmacShaKeyFor` (HS256/HS384/HS512 depending on key length), secret >= 32 bytes required with no default
- [x] `docs/SECURITY.md` updated to describe implemented controls only (auth/account, website ownership, upload intake, archive validation/extraction table, pipeline/storage, hosting headers/CSP, frontend security, verification, operational recommendations)
- [x] Full backend suite: `mvn -B -ntp test` -> 115 tests, 0 failures, 0 errors (20 test classes)
- [x] Full frontend suite: `npm test` -> 13 files / 83 tests passed; `npm run lint` clean; `npm run build` succeeds
- [x] Confirmed no TODO/FIXME placeholders in backend or frontend source

## Phase 12 - Documentation and local deployment ✅

- [x] `README.md` finalized (all 12 phases complete, features, repository layout, quick start, verification commands, full env table, production notes, docs links)
- [x] `docs/ARCHITECTURE.md` finalized: real package/class names, upload pipeline and storage layout, archive rules table, hosting engine, frontend architecture, key decisions/trade-offs, phase table
- [x] `docs/DATABASE.md` finalized: schema, constraints, indexes, ownership rules, Flyway workflow, live-hosting condition based on `storage_path` (failed redeploy keeps previous release live)
- [x] `docs/API.md` finalized: envelopes, error codes, auth/admin/website/dashboard/upload/deployment/status endpoints and the public hosting endpoint with headers/CSP
- [x] `docs/SECURITY.md` finalized with verification section referencing test classes
- [x] `docs/INSTALLATION.md` written: prerequisites, MySQL setup (least-privilege user, both localhost and 127.0.0.1), `.env` configuration and reference, dev run, packaged JAR run, frontend dev/preview/build, production origin isolation, reverse-proxy notes, live walkthrough, troubleshooting
- [x] `docs/TESTING.md` written: results summary, backend test profile and inventory (20 classes/115 tests), frontend setup and inventory (13 files/83 tests), conventions, test data isolation, live MySQL verification results, Windows/OneDrive notes
- [x] `.env.example` / `frontend/.env.example` contain placeholders only; `.env` remains git-ignored; no git commits made (per user request)
- [x] Packaged backend JAR (`mvn -B -ntp -DskipTests package`) and ran it against MySQL 8.4 (`zeno_db`, Flyway v2, `ddl-auto: validate`): **110/110 live HTTP assertions passed**
  - Auth/accounts: register/login duplicate rules, generic 401s, `/api/auth/me`, logout revocation, password change validation + full token invalidation, admin endpoint 403/200/403 via role toggle
  - Upload pipeline: valid site -> `PUBLISHED`, status/details/list/search/filter/sort/deployments/dashboard fields
  - Hosting: root/subdir/CSS/JS content types, trailing-slash 302, hardening headers + CSP, missing/unknown 404, traversal rejected
  - Redeploy v2 active + hosted content switch; redeploy without `index.html` -> `FAILED` while v2 stays live and served
  - Hostile archives: ZIP traversal never escapes (checked storage/staging/parent dirs), `.exe` and disguised PE (magic bytes) rejected, failed sites not hosted
  - Upload validation: duplicate slug `409` with `fieldErrors.projectSlug`, non-ZIP `400` with `fieldErrors.file`, short name `400`, unauthenticated `401`
  - Ownership/IDOR: user B gets 404 on user A's details/update/delete/deployments/status/redeploy; own lists/dashboard empty
  - Update/slug rename moves release tree, old slug 404, new slug live; duplicate slug rename `409` leaves other website untouched
  - Delete removes DB rows, deployments and storage tree; second delete 404
  - Direct DB/log checks: Flyway 1 & 2 success, BCrypt `$2a$` 60-char hashes, `token_version` incremented, relative `storage_path` matches release dir, admin users response omits passwords, 0 server errors, audit events emitted (REGISTER, LOGIN, LOGOUT, PASSWORD_CHANGE, UPLOAD_START, DEPLOYMENT_STATUS, DEPLOYMENT, WEBSITE_UPDATE, WEBSITE_DELETE, ADMIN_USERS_LIST)
- [x] Cleanup: test users/websites/deployments deleted from `zeno_db` (0/0/0), temporary storage and harness removed, backend process stopped and port 18080 released
- [x] Final re-verification of backend tests, frontend tests, lint and build completed after all final edits (see `docs/TESTING.md` section 1)
