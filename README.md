Project Zeno - Static Website Hosting Platform
Project Zeno is a full-stack web application that lets registered users upload a static website as a ZIP archive and publish it at a unique URL:
http://localhost:8080/sites/{username}/{project-slug}/
Backend: Java 21 (built with --release 21), Spring Boot 3.5.16, Spring Web, Spring Security, Spring Data JPA, Hibernate, Flyway, JWT (JJWT 0.13.0), MySQL 8, Bean Validation, Commons Compress, JUnit 5, Mockito, H2 (tests)
Frontend: React 19, Vite, Tailwind CSS 4, React Router, Axios, React Hook Form, Lucide React, Vitest + Testing Library, ESLint
Current status: Phases 1-12 complete. Authentication, website management, ZIP upload and validation, safe extraction, asynchronous deployment pipeline, static hosting, the full React UI, automated tests and documentation are implemented. Backend: 115 tests passing; frontend: 83 tests passing across 13 files, ESLint clean, production build succeeds. See PROJECT_PROGRESS.md for the phase-by-phase checklist.
Features
Accounts and sessions: registration, login with username or email, JWT bearer authentication, logout (per-token revocation), password change (invalidates all previous tokens), admin-only user listing, per-IP rate limiting on auth and upload endpoints, audit logging.
Website management: paginated list with search, status filter and sorting; details; rename / change slug / edit description (slug changes move stored releases); delete (removes deployments and stored files); dashboard totals and recent deployments.
Upload and deployment pipeline: upload a .zip (new website or redeploy) and receive 202 Accepted; status is tracked asynchronously through UPLOADING -> VALIDATING -> EXTRACTING -> DEPLOYING -> PUBLISHED (or FAILED at any step) and polled by the UI. Failed redeployments keep the previous release live; interrupted deployments are recovered as FAILED on startup.
Archive security: limits on upload size (10 MB), extracted size (50 MB), file count (500) and path depth (10); Zip Slip/path traversal rejection; ZIP-bomb protection (declared and actual inflated sizes); symlink, nested archive and executable rejection (extension allow-list and magic bytes); duplicate/conflict detection; required root index.html; path-confined extraction into a fresh staging directory; atomic, versioned releases.
Static hosting: GET /sites/{username}/{projectSlug}/... serves only the active release with strict path validation, an allow-listed MIME map and hardening headers (X-Content-Type-Options, Referrer-Policy, X-Frame-Options, configurable Content-Security-Policy, Cross-Origin-Resource-Policy, Permissions-Policy, Cache-Control).
Frontend pages: Landing, Register, Login, Dashboard, Upload Website (including redeploy via ?websiteId=), My Websites, Website Details, Profile & Settings, NotFound - with protected/guest routes, session persistence, expired-session handling, toasts, confirm dialogs, loading/empty/error states and deployment progress polling.
Repository layout
.
├── backend/                 Spring Boot REST API + static hosting engine (Maven)
├── frontend/                React single-page application (Vite)
├── docs/                    Architecture, database, API, security, installation, testing
├── .env.example             Environment variable template (placeholders only)
├── .gitignore               Ignores .env, build output and stored uploads
├── PROJECT_PROGRESS.md      Phase-by-phase checklist and notes
└── README.md
Quick start
Detailed instructions (including MySQL setup, running the packaged JAR and troubleshooting) are in docs/INSTALLATION.md.
Prerequisites: JDK 21+ (build targets Java 21), Maven 3.9+, Node.js 20.19+ (or 22.12+), npm, MySQL 8.x.
Database: create zeno_db and a least-privilege user scoped to it:
CREATE DATABASE zeno_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'zeno'@'localhost' IDENTIFIED BY '<strong-password>';
GRANT ALL PRIVILEGES ON zeno_db.* TO 'zeno'@'localhost';
Flyway applies V1__init_schema.sql and V2__add_user_token_version.sql automatically on startup; Hibernate validates the mapping (ddl-auto: validate).
Environment: copy .env.example to .env in the repository root and fill in the database credentials and a long random ZENO_JWT_SECRET (at least 32 bytes, e.g. openssl rand -base64 48). The backend imports a git-ignored .env from backend/ or the repository root; real environment variables take precedence.
Start the backend (inside backend/):
mvn spring-boot:run
The API and hosted sites listen on http://localhost:8080.
Start the frontend (inside frontend/):
npm install
npm run dev
Open http://localhost:5173.
Verification commands
Backend (inside backend/):
mvn -B -ntp test          # 115 tests on H2 with the "test" profile
mvn -DskipTests package   # build target/zeno-backend-1.0.0-SNAPSHOT.jar
Frontend (inside frontend/):
npm test                  # Vitest: 13 files, 83 tests
npm run lint              # ESLint (0 problems)
npm run build             # production bundle in dist/
The tests do not require a running MySQL server or backend: backend tests use an in-memory H2 database in MySQL compatibility mode with storage under the OS temp directory, and frontend tests mock the API modules. See docs/TESTING.md for the full test inventory and docs/INSTALLATION.md for the live MySQL verification procedure.
Environment configuration
Variable	Purpose	Default
ZENO_DB_HOST / ZENO_DB_PORT / ZENO_DB_NAME	MySQL location and schema name	localhost / 3306 / zeno_db
ZENO_DB_USERNAME / ZENO_DB_PASSWORD	Database credentials	zeno / (empty)
ZENO_DB_POOL_SIZE	HikariCP connection pool size	10
ZENO_SERVER_PORT	Backend HTTP port	8080
ZENO_FRONTEND_URL	Public URL of the React app	http://localhost:5173
ZENO_CORS_ALLOWED_ORIGINS	Comma-separated allowed browser origins	http://localhost:5173
ZENO_JWT_SECRET	JWT HMAC signing key (>= 32 bytes, required; app refuses to start without it)	(none - refused)
ZENO_JWT_ISSUER	JWT issuer claim	zeno
ZENO_JWT_EXPIRATION_MINUTES	Access token lifetime	30
ZENO_BCRYPT_STRENGTH	BCrypt work factor (4-31)	12
ZENO_STORAGE_ROOT / ZENO_STAGING_ROOT	Where published sites / temp staging live (same filesystem recommended)	./storage/sites / ./storage/tmp
ZENO_MAX_UPLOAD_SIZE	Max ZIP upload size	10MB
ZENO_MAX_UPLOAD_REQUEST_SIZE	Max size of the whole multipart request	12MB
ZENO_MAX_EXTRACTED_SIZE	Max extracted size per site	50MB
ZENO_MAX_FILE_COUNT	Max files per archive	500
ZENO_MAX_ARCHIVE_DEPTH	Max path depth (segments) inside an archive	10
ZENO_HOSTED_CSP	Content-Security-Policy header for hosted files	restrictive default (see application.yml / .env.example)
ZENO_RATE_LIMIT_ENABLED	Enable API rate limiting	true
ZENO_RATE_LIMIT_AUTH_PER_MINUTE	Auth requests per minute per IP	10
ZENO_RATE_LIMIT_UPLOAD_PER_MINUTE	Uploads per minute per IP	5
VITE_API_BASE_URL	Backend base URL used by the frontend (frontend/.env)	http://localhost:8080
The storage paths are resolved relative to the backend working directory; ZENO_STORAGE_ROOT / ZENO_STAGING_ROOT env values override the default ./storage/... locations. Never commit a real .env file or any secret; .env.example and frontend/.env.example contain placeholders only.
Production notes
Serve the API and frontend over HTTPS and restrict ZENO_CORS_ALLOWED_ORIGINS to the exact frontend origin.
Serve /sites/** from a separate origin than the dashboard/API in production (reverse proxy or dedicated hostname) so uploaded HTML/JS cannot access the dashboard's stored token; tighten ZENO_HOSTED_CSP as needed.
The token revocation store and rate limiter are in-memory, which is correct for a single backend instance; replace them with shared stores (for example Redis) when scaling out.
Change any weak database administrator passwords; the application only uses the least-privilege zeno user.
Documentation
docs/ARCHITECTURE.md - system context, backend layers and packages, API overview, data model, upload/deployment pipeline, storage layout, archive rules, hosting engine, security architecture, frontend architecture and key trade-offs
docs/DATABASE.md - tables, columns, constraints, indexes, ownership rules and migration workflow
docs/API.md - envelopes, error codes, auth/admin/website/ dashboard/upload/deployment/status endpoints and the public hosting endpoint
docs/SECURITY.md - implemented controls: password storage, JWT, revocation, RBAC/IDOR, upload intake, archive validation, safe extraction, pipeline/storage security, hosting headers/CSP, frontend security and operational recommendations
docs/INSTALLATION.md - prerequisites, MySQL setup, configuration, running in development and as a packaged JAR, live verification walkthrough and troubleshooting
docs/TESTING.md - backend/frontend test inventory, commands, how to add tests, live end-to-end verification and results
