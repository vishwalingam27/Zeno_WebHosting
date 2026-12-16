# Project Zeno - Testing Guide

Project Zeno has three layers of verification:

1. **Backend automated tests** - JUnit 5 + Mockito + Spring Boot Test on an
   in-memory H2 database in MySQL compatibility mode. No MySQL server or other
   external service is needed.
2. **Frontend automated tests** - Vitest + Testing Library on `jsdom` with the
   API service modules mocked. No backend is needed.
3. **Live end-to-end verification** - the packaged backend JAR against a real
   MySQL 8 database, driven over HTTP, plus direct database/log inspection. See
   section 6.

## 1. Result summary

Verified on 16 December 2026 (Windows 11, JDK 25.0.2 compiling for Java 21,
Maven 3.9.13, Node 24.14.0, npm 11.9.0, MySQL 8.4.8):

| Check | Command | Result |
| ----- | ------- | ------ |
| Backend test suite | `mvn -B -ntp test` (in `backend/`) | **115 tests, 0 failures, 0 errors, 0 skipped** - BUILD SUCCESS |
| Backend production package | `mvn -B -ntp -DskipTests package` (in `backend/`) | BUILD SUCCESS, executable JAR built |
| Frontend test suite | `npm test` (in `frontend/`) | **13 test files, 83 tests passed** |
| Frontend lint | `npm run lint` (in `frontend/`) | 0 errors, 0 warnings |
| Frontend production build | `npm run build` (in `frontend/`) | BUILD SUCCESS, `dist/` generated |
| Live MySQL end-to-end check | Packaged JAR on port 18080 | **110 / 110 HTTP checks passed**, plus database/log checks, 0 server errors |

## 2. Backend tests

### Running

From the repository root:

```powershell
cd backend
mvn -B -ntp test
```

Run a single test class or method while iterating:

```powershell
mvn -B -ntp test -Dtest=AuthControllerIntegrationTest
mvn -B -ntp test -Dtest=ArchiveValidatorTest#rejectsUnsafePaths
```

Surefire reports are written to `backend/target/surefire-reports/`.

Notes for Windows PowerShell 5.1: if you pipe Maven output through another
command (`| Select-String ...`), `$LASTEXITCODE` can look like 1 even when the
build succeeded. Check for `BUILD SUCCESS` in the output rather than relying on
the pipeline exit code.

### Test profile

All tests use `@ActiveProfiles("test")`, which loads
`backend/src/test/resources/application-test.yml`. Compared to production
configuration it:

| Setting | Test value | Why |
| ------- | ---------- | --- |
| Datasource | H2 in-memory, `jdbc:h2:mem:zeno_test;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1` | Fast, isolated, MySQL-compatible SQL and identifier casing. |
| Schema | Flyway disabled; `ddl-auto: create-drop` | Hibernate builds the schema from the entities for tests; Flyway + `validate` is verified separately against real MySQL (section 6). |
| Storage roots | `${java.io.tmpdir}/zeno-test-storage/sites` and `${java.io.tmpdir}/zeno-test-storage/tmp` | Keeps test files out of the synced workspace (see section 7). |
| BCrypt strength | `4` | Keeps registration/login tests fast while still exercising BCrypt. |
| Rate limiting | Disabled by default (`ZENO_RATE_LIMIT_ENABLED=false`) | Tests are not throttled; `RateLimitIntegrationTest` enables it explicitly with small limits. |
| JWT | Test secret/issuer/duration | Pure test configuration; no real secret is used. |

Integration tests use `MockMvc` with the full Spring context and real security
filters, services, repositories and filesystem storage (under the temp
directory). Unit tests (validators, archive rules, storage, JWT, rate limiter,
revocation store, audit) run without a Spring context.

### Backend test inventory (20 test classes, 115 tests)

| Test class | Tests | What it covers |
| ---------- | ----- | -------------- |
| `ZenoApplicationTests` | 1 | Spring context loads with the test profile. |
| `auth.AuthControllerIntegrationTest` | 15 | Register creates a BCrypt-hashed account and returns a signed token; duplicate username/email (`409` with field errors); validation errors; malformed JSON returns a safe `400`; login with username or email (case-insensitive); generic `401` for wrong password and unknown account; blank-field validation; protected endpoints reject missing/invalid/foreign tokens; `/api/auth/me`; unknown API path returns a `404` envelope; logout revokes only the presented token; password change wrong current password / reuse rejection; successful password change invalidates all existing tokens; admin endpoint requires `ROLE_ADMIN`; CORS allows the configured origin and rejects others. |
| `auth.RateLimitIntegrationTest` | 2 | Auth bucket returns `429` with `Retry-After` after the configured limit; upload bucket is enforced for `POST /api/websites/upload`; upload tester storage and staging directories cleaned up. |
| `config.JwtPropertiesTest` | 3 | JWT secret validation (missing, too short, valid) and defaults. |
| `hosting.HostingIntegrationTest` | 6 | Full upload-to-hosting flow: hosted root/assets with correct content types and security headers, nested paths, directory indexes, spaces/non-ASCII names and `application/octet-stream` fallback, custom entry filename for the root document, `404` for unpublished/unknown/deleted sites and missing files, failed redeploy keeps the old release live, path traversal/firewall hostile URLs never escape the release directory, unknown HTTP methods and missing slug handled safely. |
| `hosting.HostingCspOverrideIntegrationTest` | 1 | `ZENO_HOSTED_CSP` / `app.hosting.csp` override is sent as the hosted `Content-Security-Policy` header. |
| `repository.UserRepositoryTest` | 4 | Saves a user with default role and audit timestamps; finds users case-insensitively; rejects duplicate username and duplicate email. |
| `repository.WebsiteRepositoryTest` | 5 | Saves a website with owner and defaults; owner-scoped lookup hides other users' websites; same slug is allowed for different users but not within one account; finds a website by username + slug for public hosting; counts websites per owner and status. |
| `repository.DeploymentRepositoryTest` | 9 | New deployment starts as `UPLOADING` with zero counters; version numbering starts at zero and is counted per website; duplicate version for the same website rejected; history newest-first and latest deployment resolved; deployment lookup scoped to its website; recent activity scoped to owner and newest-first; counts per owner/status; non-terminal deployments found for startup recovery; bulk delete removes only one website's deployments. |
| `security.JwtServiceTest` | 9 | Token generation and claims (`sub`, `username`, `role`, `tv`, `jti`, `iss`, `iat`, `exp`), tampered/expired/wrong-issuer tokens rejected, token-version extraction, expiration. |
| `security.RateLimitServiceTest` | 4 | Sliding-window allow/deny logic, window expiry, independent keys, retry-after calculation. |
| `security.InMemoryTokenRevocationStoreTest` | 3 | Reports a revoked `jti` until its natural expiry, forgets entries after expiry, and extends the remembered expiry when revoked again. |
| `service.AuditServiceTest` | 2 | Replaces control characters to prevent log injection; handles null values and truncates long values. |
| `storage.ArchiveValidatorTest` | 13 | ZIP validation: valid archives, missing root `index.html`, traversal/absolute/backslash/drive paths, reserved names, executable and nested archive rejection, magic-byte detection (PE/ELF/Mach-O/class/shebang), symlink/special-file rejection, junk skipping, duplicate/conflict detection, declared and actual inflated size limits, file-count and depth limits, junk-only archives. |
| `storage.SafeZipExtractorTest` | 7 | Extraction re-validation, path confinement, no overwrite (`CREATE_NEW`), prefix/directory conflicts, running limits, symlink and post-extraction `index.html` checks, cleanup on failure. |
| `storage.StorageServiceTest` | 10 | Creates root/staging directories; resolves website and release paths inside the storage root; rejects unsafe segments and traversal; moves a website tree and relocates `storagePath`; replaces a stale target directory; deletes a website tree and ignores missing directories; `placeRelease` moves a verified staging directory into the release layout; rejects sources outside staging and targets outside the root; `cleanStaging` removes leftover children only; `deleteRecursively` refuses paths outside the storage area. |
| `upload.UploadControllerIntegrationTest` | 8 | New website upload runs the pipeline, publishes the release and cleans staging; metadata/file extension/empty/duplicate validation (including explicit duplicate slug `409`); generated slugs derived from the name with numeric suffixes when taken; failed redeploy keeps the previous release live and the next version publishes; redeploy enforces ownership and rejects concurrent deployments; unsafe or invalid archives fail with safe messages and leave no active release; upload larger than the configured limit returns `413`; interrupted deployments are marked `FAILED` by startup recovery. |
| `validation.PasswordValidatorTest` | 3 | Password policy rules (length, upper/lower, digit, special; 8-64). |
| `validation.UsernameValidatorTest` | 3 | Username format/length rules and normalization. |
| `website.WebsiteControllerIntegrationTest` | 7 | List is owner-scoped and supports search/filter/sort/pagination; details of owned websites only (other users' websites hidden); update validates input and enforces slug uniqueness per owner; renaming the slug moves stored releases and updates `storagePath`; delete removes deployments and files only for the owner; deployments and status are owner-scoped and report the active release; dashboard shows own counts and recent deployments. |

`support.ZipTestSupport` is a shared helper for building test archives (not a
test class).

### What is intentionally not covered by backend automated tests

- Flyway migrations and `ddl-auto: validate` against real MySQL 8 (Flyway is
  disabled and Hibernate creates the schema in the `test` profile). These are
  verified by the live run in section 6 and every time the application starts
  against MySQL.
- Real SMTP/email, external storage or multi-node coordination - none exist in
  the application.

## 3. Frontend tests

### Running

From the repository root:

```powershell
cd frontend
npm test            # single run
npm run test:watch  # watch mode
npx vitest run src/pages/UploadWebsitePage.test.jsx   # single file
npm run lint
npm run build
```

### Setup

- `vite.config.js` configures Vitest with `environment: 'jsdom'`,
  `globals: true`, `setupFiles: './src/test/setup.js'`, `css: true` and
  `restoreMocks: true` (mocks are restored between tests).
- `src/test/setup.js` registers `@testing-library/jest-dom` matchers, stubs
  `window.scrollTo` (not implemented in jsdom), provides a browser-shaped
  `navigator.clipboard.writeText` when missing, and runs `cleanup()` plus
  `localStorage.clear()` after every test.
- `src/test/utils.jsx` provides shared helpers: `renderWithProviders` (wraps
  components in `MemoryRouter` and `ToastProvider` with a stubbed
  `AuthContext` whose user/session and callbacks tests can control),
  `apiError` (builds Axios-like error objects from the backend envelope) and
  `makeZipFile`.
- Tests mock the service modules (`authService`, `websiteService`) with
  `vi.mock`, so UI behaviour is tested without a backend. `services/api.test.js`
  tests the Axios instance, token attachment, 401 handling, error mapping and
  envelope unwrapping directly.
- Upload/status polling tests shorten polling intervals by mocking
  `../utils/constants` with `importOriginal` so suites stay fast.

### Frontend test inventory (13 files, 83 tests)

| Test file | Tests | What it covers |
| --------- | ----- | -------------- |
| `src/App.test.jsx` | 6 | Route table: guests see the landing page, unknown routes show not-found, guests are redirected to login and returned to the originally requested page, a stored token restores the session, an invalid stored token is cleared with an "expired" notice, signed-in users are sent away from guest-only pages. |
| `src/layouts/AppLayout.test.jsx` | 4 | Navigation and user info rendering, mobile drawer open/close, drawer closes after navigation, sign-out returns to the landing page. |
| `src/pages/LandingPage.test.jsx` | 2 | Guest hero/features with sign-up calls to action; authenticated visitors see dashboard/upload links instead. |
| `src/pages/LoginPage.test.jsx` | 8 | Required-field validation; normal sign-in navigates to the dashboard; returns to the originally requested page; shows the backend error message for invalid credentials; maps backend field errors; includes the retry delay when rate limited; explains why the user was signed out; links to the registration page. |
| `src/pages/RegisterPage.test.jsx` | 5 | Live password checklist; rejects weak passwords and mismatched confirmation without calling the API; validates username format; registers with normalized values and navigates to the dashboard; maps server-side field conflicts (`USERNAME_TAKEN`, `EMAIL_TAKEN`) and general errors. |
| `src/pages/DashboardPage.test.jsx` | 4 | Summary counts, quick actions and recent deployments; first-run onboarding state; error state and retry; manual refresh. |
| `src/pages/UploadWebsitePage.test.jsx` | 8 | Local form/archive validation; uploads the archive, follows the pipeline and shows the published site; maps server-side field errors and rate limits back onto the form; shows the deployment failure reason and lets the user try again; reports a polling error as a failed deployment; redeploys an existing website via `?websiteId=`; warns and disables the form while the redeploy target is still in progress; explains when the redeploy target does not exist. |
| `src/pages/MyWebsitesPage.test.jsx` | 8 | Website rows with status/hosted link/actions; first-run empty state; debounced search; status filtering and clear-filters empty state; pagination; delete confirmation and refresh; cancel delete keeps the website; error alert with retry. |
| `src/pages/WebsiteDetailsPage.test.jsx` | 9 | Live overview/hosted URL/deployment history; previously published release stays live when the latest deployment fails; polls an in-progress deployment and stops once published; edits metadata and updates the page; maps slug conflicts and general errors onto the edit dialog; deletes after confirmation and returns to the list; keeps the website when deletion is cancelled or fails; not-found state for unknown websites; retries after a load error. |
| `src/pages/ProfileSettingsPage.test.jsx` | 6 | Account summary; validates the new password locally before calling the API; password change clears the session and asks the user to sign in again; shows server-side password errors next to the field; shows a general error when the server rejects without field errors; signs the user out. |
| `src/services/api.test.js` | 5 | `getApiError` uses the backend envelope and falls back for empty bodies/timeouts/network errors; `unwrapData` resolves the envelope payload; the Axios interceptor attaches the stored token and reports unauthorized (401) responses. |
| `src/utils/format.test.js` | 9 | Slug normalization matching the backend, fallback slug, byte/date/relative-time/number formatters, initials, `hostedUrl` prefixing. |
| `src/utils/validators.test.js` | 9 | Password policy (valid/invalid/live checklist), full name, username, email, project metadata, ZIP file validation (missing/non-zip/empty/oversized). |

### Adding tests - conventions and pitfalls

- Backend integration tests: annotate with `@SpringBootTest` +
  `@AutoConfigureMockMvc` + `@ActiveProfiles("test")`; get the caller identity
  from real registered tokens rather than mocking authentication when testing
  authorization. Build archives with `ZipTestSupport`. Clean up any files you
  create outside the standard storage roots (for example the rate-limit test's
  website directory).
- Frontend tests: prefer role/label queries over CSS selectors. Common pitfalls
  seen while writing these suites:
  - `userEvent.setup()` replaces `navigator.clipboard`; assign a `vi.fn()`
    `writeText` after calling `setup()` when testing copy actions.
  - Labels such as "Password" can match more than one input on the Register
    page; use `{ selector: 'input' }` with anchored regexes.
  - "Published", "Version N" or "Active release" often appear in more than one
    place; scope with `within(...)` or use `getAllByText`.
  - `userEvent.upload` enforces the input's `accept` attribute unless you pass
    `{ applyAccept: false }`.
  - When mocking `../utils/constants` to shorten polling intervals, spread the
    original module (`importOriginal`) so other exports stay intact.
- Keep components free of synchronous `setState` calls in effect bodies and use
  `useWatch({ control, name })` instead of `watch(...)` so the ESLint React
  Compiler rules stay clean.

## 4. Build and lint

```powershell
# backend
cd backend
mvn -B -ntp -DskipTests package

# frontend
cd frontend
npm run lint
npm run build
```

The production frontend bundle is emitted to `frontend/dist/`. It is a static
single-page app; the backend JAR is a self-contained Spring Boot executable JAR
(`backend/target/zeno-backend-1.0.0-SNAPSHOT.jar`).

## 5. Test data and isolation

- Backend tests never touch the real `zeno_db` database: the `test` profile uses
  an in-memory H2 database in MySQL compatibility mode, recreated for the test
  context (`create-drop`).
- Test storage roots are under `${java.io.tmpdir}/zeno-test-storage/...`, not
  inside the project tree. Files created by tests are removed by the tests
  themselves (release deletion, staging cleanup, rate-limit cleanup) and the
  remaining empty directories are harmless.
- `ArchiveValidatorTest` and `SafeZipExtractorTest` pass paths under
  `target/test-storage/...` to `StorageProperties`, but only use JUnit
  `@TempDir` directories for actual files.
- Frontend tests never perform real network calls; Axios/service modules are
  mocked. Toast and auth state live in memory per test render.

## 6. Live end-to-end verification (MySQL 8)

The automated backend suite runs on H2, so the project was also verified live
against MySQL 8.4.8 with the packaged JAR. The manual walkthrough is documented
in [INSTALLATION.md](INSTALLATION.md) section 7; this section records what was
checked for this delivery.

**Environment:** packaged `zeno-backend-1.0.0-SNAPSHOT.jar`, port 18080,
temporary storage roots outside the workspace, real root `.env` database
credentials, Flyway already at schema version 2. Rate limits were raised for
the test run (auth 200/min, upload 100/min) because the script sends many
requests from one IP.

**Result: 110 of 110 HTTP assertions passed** and no `ERROR` or exception lines
were logged by the server. The checks covered:

- **Authentication and accounts:** register two users (`201`), lower-cased
  username, `tokenType: "Bearer"`, no password field in responses; duplicate
  username and case-insensitive duplicate email (`409 USERNAME_TAKEN` /
  `EMAIL_TAKEN`); invalid registration (`400 VALIDATION_FAILED`); login with
  username, with upper-case email, wrong password and unknown user (same
  generic `401 INVALID_CREDENTIALS` message); `/api/auth/me` with and without a
  token; garbage token rejected (`401`); normal user on `/api/admin/users`
  (`403 ACCESS_DENIED`); logout revokes the token; change-password wrong
  current password (`400 INVALID_CURRENT_PASSWORD`), same password
  (`400 PASSWORD_UNCHANGED`), success message, old token invalid, old password
  rejected, new password logs in and the new token works.
- **Upload pipeline:** new website upload (`202`, `UPLOADING`, version 1,
  hosted URL `/sites/<user>/<slug>/`) reaches `PUBLISHED` with
  `live: true`, `activeVersion: 1`, `fileCount: 4`, nonzero size, active latest
  deployment and no error; website details expose the expected fields and hide
  `storagePath`; list supports pagination, search, status filter and sort;
  invalid status filter and non-whitelisted sort field return `400`;
  deployment history shows the active flag; dashboard counts and recent
  deployments match.
- **Hosting:** root serves `index.html` (`200`, `text/html`); headers
  `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Referrer-Policy: no-referrer`, `Content-Security-Policy` with
  `default-src 'self'` and `frame-ancestors 'none'`,
  `Cross-Origin-Resource-Policy: same-origin`, `Permissions-Policy` and
  `Cache-Control: no-cache`; CSS (`text/css`) and JS (`text/javascript`)
  content types; nested directory index; missing file plain empty `404`;
  unknown site `404`; bare site URL `302` to trailing slash; traversal attempts
  (`../`, `%2e%2e`) rejected; only the isolated temp storage is used.
- **Redeploy and failed redeploy:** second version uploads as version 2 and
  becomes active, hosted content switches to v2, deployment history flags only
  v2 as active; a redeploy ZIP without root `index.html` ends `FAILED` with a
  safe "Missing index.html" message, leaves `live: true` and
  `activeVersion: 2`, keeps serving v2, mirrors `FAILED` in the website status
  and dashboard.
- **Hostile archives:** path traversal entry -> `FAILED`, never live, no file
  escaped staging/release/trash directories; `.exe` file rejected; PE magic
  bytes disguised as `.png` rejected; failed website URL returns `404`.
- **Upload validation and conflicts:** explicit duplicate slug -> `409
  SLUG_TAKEN` with `fieldErrors.projectSlug`; non-ZIP filename -> `400
  VALIDATION_FAILED` with `fieldErrors.file`; too-short project name -> `400`
  with `fieldErrors.projectName`; upload without token -> `401`; user B
  redeploying user A's website -> `404`.
- **Ownership / IDOR:** user B gets `404 NOT_FOUND` on user A's website
  details, update, delete, deployment history and status; user B's list and
  dashboard are empty.
- **Update, slug rename and storage move:** `PUT` renames the project and slug,
  returns the new URL, preserves status; new slug serves v2; old slug `404`;
  release tree moved under the new slug directory and old directory removed;
  deployment history still accessible; invalid slug -> `400` with
  `fieldErrors.projectSlug`; renaming onto a slug already used by the same
  user's other website -> `409 SLUG_TAKEN` and the other website is untouched.
- **Delete:** deletes website, deployments rows and storage tree; hosted URL
  `404`; second delete `404`; failed websites deletable; list empty afterwards.
- **Direct database and log checks:** `flyway_schema_history` has versions 1
  and 2 successful; passwords stored as 60-character BCrypt `$2a$` hashes;
  `token_version` incremented after a password change; after promoting a test
  user to `ADMIN` in MySQL, `GET /api/admin/users` returned `200` with a
  paginated user list and no password fields, and reverting the role made the
  same token receive `403`; a fresh upload wrote a relative `storage_path`
  (`<username>/<slug>/releases/v1`) whose release directory exists under the
  configured storage root; deleting the website removed the database rows and
  release directory and left the staging area empty; audit logger emitted
  `REGISTER`, `LOGIN`, `LOGOUT`, `PASSWORD_CHANGE`, `UPLOAD_START`,
  `DEPLOYMENT_STATUS`, `DEPLOYMENT`, `WEBSITE_UPDATE`, `WEBSITE_DELETE` and
  `ADMIN_USERS_LIST` events.
- **Cleanup:** all temporary test users/websites/deployments were deleted from
  `zeno_db` (final counts 0/0/0), the temporary storage directory and test
  scripts were removed, the backend process was stopped and port 18080 was
  released.

The live script was a temporary PowerShell verification harness and is not part
of the repository; the walkthrough in `INSTALLATION.md` covers the same flows
in a copy-pasteable form.

## 7. Windows / OneDrive notes

The development workspace for this delivery lives inside a OneDrive-synced
folder. During earlier test runs, deleting freshly written staging directories
inside the workspace intermittently failed with `AccessDeniedException` because
OneDrive (or antivirus) briefly held directory handles, which surfaced as
flaky `Staging directory was not cleaned up` failures.

The fix was to point the **test** profile storage roots at
`${java.io.tmpdir}/zeno-test-storage/sites` and `.../tmp` (the OS temp
directory is outside OneDrive). Tests now pass reliably from the synced
workspace. If you move the project or still see directory-lock issues:

- Keep `application-test.yml` storage roots outside any synced folder, or
- Run Maven from a path that is not synced (for example `C:\dev\...`), or
- Pause OneDrive sync / exclude `target/` while running the tests.

Production/development storage paths (`ZENO_STORAGE_ROOT`,
`ZENO_STAGING_ROOT`) are configurable for the same reason; keep them on a
local, non-synced filesystem on the same drive for atomic moves.
