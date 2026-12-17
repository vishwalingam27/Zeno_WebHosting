                                                          #Project Zeno – Static Website Hosting Platform

**Project Zeno** is a full-stack static website hosting platform that allows registered users to upload their websites as ZIP archives and publish them instantly at unique URLs.

Users can manage their hosted websites, monitor deployment progress, update website details, and redeploy new versions through a simple web interface.

**Local application URL:** http://localhost:8080

---

## 1. Technology Stack

### Backend
- Java 21
- Spring Boot 3.5.16
- Spring Web
- Spring Security
- Spring Data JPA and Hibernate
- MySQL 8
- Flyway Database Migration
- JWT Authentication (JJWT 0.13.0)
- Bean Validation
- Apache Commons Compress
- JUnit 5 and Mockito
- H2 Database for testing

### Frontend
- React 19
- Vite
- Tailwind CSS 4
- React Router
- Axios
- React Hook Form
- Lucide React
- Vitest and React Testing Library
- ESLint

---

## 2. Project Status

**Development status: Phases 1–12 completed.**

The core application has been implemented, including authentication, website management, secure ZIP uploads, automated deployment, static website hosting, frontend integration, testing, and technical documentation.

### Test and Build Results

| Component | Status |
|---|---|
| Backend tests | 115 passing |
| Frontend tests | 83 passing |
| Frontend test files | 13 |
| ESLint | No problems |
| Production build | Successful |
| Documentation | Completed |

See `PROJECT_PROGRESS.md` for the phase-by-phase development checklist.

---

## 3. Key Features

### 3.1 User Authentication and Account Security
- User registration and login.
- Login using username or email.
- JWT-based authentication.
- Token revocation during logout.
- Password changes invalidate previously issued tokens.
- Role-based access control.
- Admin-only user management.
- IP-based rate limiting for authentication and upload endpoints.
- Audit logging for important operations.

### 3.2 Website Management
- View all hosted websites with pagination.
- Search websites by relevant details.
- Filter websites by deployment status.
- Sort website listings.
- View individual website details.
- Rename websites and update their project slugs.
- Edit website descriptions.
- Delete websites and their associated deployments and stored files.
- View dashboard statistics and recent deployment activities.

### 3.3 ZIP Upload and Deployment
Users can upload a static website as a ZIP archive.

The platform supports:
- Uploading a ZIP archive for a new website.
- Redeploying an existing website.
- Upload size validation.
- Automatic archive validation and extraction.
- Background deployment processing.
- Deployment status tracking.
- Versioned website releases.
- Retaining the previous published version when a redeployment fails.
- Recovery of interrupted deployments during application startup.

The upload API responds with `202 Accepted`, and deployment continues asynchronously.

**Deployment lifecycle:**

`UPLOADING → VALIDATING → EXTRACTING → DEPLOYING → PUBLISHED`

If an error occurs during deployment, the status changes to `FAILED`.

### 3.4 ZIP Archive Security

Project Zeno implements multiple security checks to prevent malicious or invalid archive uploads.

| Security control | Limit or behavior |
|---|---|
| Maximum ZIP upload size | 10 MB |
| Maximum extracted size | 50 MB |
| Maximum file count | 500 |
| Maximum archive path depth | 10 |
| Path traversal | Rejected |
| ZIP bomb protection | Declared and actual extracted sizes checked |
| Symbolic links | Rejected |
| Nested archives | Rejected |
| Executable files | Rejected |
| Duplicate or conflicting files | Detected |
| Required entry file | Root-level `index.html` |

Additional protections include:
- File extension allow-list validation.
- File signature (magic byte) validation.
- Safe extraction into isolated staging directories.
- Path-confined file extraction.
- Atomic, versioned releases.

These controls help prevent unsafe file extraction and reduce the risk of malicious uploads.

### 3.5 Static Website Hosting

After successful deployment, each website is available through a unique URL.

**Hosting URL pattern:**

`http://localhost:8080/sites/{username}/{projectSlug}/`

Example:

`http://localhost:8080/sites/vishwa/portfolio/`

The hosting engine:
- Serves files only from the active published release.
- Supports website assets and nested paths.
- Validates requested file paths.
- Uses an allow-listed MIME type mapping.
- Applies HTTP security headers.
- Supports configurable Content Security Policy (CSP).
- Controls caching behavior.

Security headers include:
- `X-Content-Type-Options`
- `Referrer-Policy`
- `X-Frame-Options`
- `Content-Security-Policy`
- `Cross-Origin-Resource-Policy`
- `Permissions-Policy`
- `Cache-Control`

### 3.6 Frontend Application

The React application provides the following pages:

1. Landing Page
2. User Registration
3. Login
4. Dashboard
5. Upload Website
6. My Websites
7. Website Details
8. Profile and Settings
9. Not Found Page

Frontend functionality includes:
- Protected and guest-only routes.
- Session persistence.
- Expired-session handling.
- Toast notifications.
- Confirmation dialogs.
- Loading, empty, and error states.
- Real-time deployment progress polling.
- Website redeployment through the existing website management flow.

---

## 4. Repository Structure

```text
Project-Zeno/
│
├── backend/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/
│   │   │   └── resources/
│   │   └── test/
│   └── pom.xml
│
├── frontend/
│   ├── public/
│   ├── src/
│   ├── package.json
│   └── vite.config.js
│
├── docs/
│   ├── API.md
│   ├── ARCHITECTURE.md
│   ├── DATABASE.md
│   ├── INSTALLATION.md
│   ├── SECURITY.md
│   └── TESTING.md
│
├── .env.example
├── .gitignore
├── PROJECT_PROGRESS.md
└── README.md
```

---

## 5. Installation and Setup

For detailed installation instructions, troubleshooting, and production setup, refer to `docs/INSTALLATION.md`.

### 5.1 Prerequisites

Install the following tools before starting:

- JDK 21 or later
- Maven 3.9+
- Node.js 20.19+ or 22.12+
- npm
- MySQL 8.x
- Git

### 5.2 Clone the Repository

```bash
git clone https://github.com/vishwalingam27/WebHosting.git
cd WebHosting
```

### 5.3 Configure the MySQL Database

Open MySQL and execute:

```sql
CREATE DATABASE zeno_db
CHARACTER SET utf8mb4
COLLATE utf8mb4_unicode_ci;

CREATE USER 'zeno'@'localhost'
IDENTIFIED BY '<strong-password>';

GRANT ALL PRIVILEGES ON zeno_db.*
TO 'zeno'@'localhost';
```

Use a strong database password.

Flyway automatically applies the database migrations:

- `V1__init_schema.sql`
- `V2__add_user_token_version.sql`

Hibernate validates the database schema using `ddl-auto: validate`.

### 5.4 Configure Environment Variables

Copy the example environment file into the repository root:

```bash
copy .env.example .env
```

On Linux or macOS, use:

```bash
cp .env.example .env
```

Update the database credentials and generate a secure JWT signing key.

Example:

```env
ZENO_DB_HOST=localhost
ZENO_DB_PORT=3306
ZENO_DB_NAME=zeno_db
ZENO_DB_USERNAME=zeno
ZENO_DB_PASSWORD=your_database_password

ZENO_JWT_SECRET=your_long_random_secret_key
ZENO_JWT_ISSUER=zeno
ZENO_JWT_EXPIRATION_MINUTES=30
```

The JWT secret must contain at least 32 bytes.

You can generate a random secret using:

```bash
openssl rand -base64 48
```

The backend loads the ignored `.env` file from the repository root or backend directory. Actual environment variables take precedence.

**Important:** Never commit your real `.env` file, database passwords, or JWT secrets to GitHub.

### 5.5 Start the Backend

Open a terminal and navigate to the backend directory:

```bash
cd backend
```

Start the Spring Boot application:

```bash
mvn spring-boot:run
```

The backend API and static website hosting service will be available at:

http://localhost:8080

### 5.6 Start the Frontend

Open another terminal:

```bash
cd frontend
```

Install dependencies:

```bash
npm install
```

Start the React development server:

```bash
npm run dev
```

Open the application in your browser:

http://localhost:5173

---

## 6. Verification and Testing

Project Zeno includes automated backend and frontend tests.

### 6.1 Backend Testing

Run these commands inside the `backend/` directory.

Run all backend tests:

```bash
mvn -B -ntp test
```

Build the application:

```bash
mvn -DskipTests package
```

The generated JAR file:

```text
backend/target/zeno-backend-1.0.0-SNAPSHOT.jar
```

The backend test suite uses an in-memory H2 database in MySQL compatibility mode. A running MySQL server is not required for these automated tests.

### 6.2 Frontend Testing

Run these commands inside the `frontend/` directory.

Run tests:

```bash
npm test
```

Check code quality:

```bash
npm run lint
```

Generate the production build:

```bash
npm run build
```

The production bundle is generated inside:

```text
frontend/dist/
```

Frontend tests use mocked API modules and do not require a running backend.

For the complete test inventory and live verification procedure, see `docs/TESTING.md`.

---

## 7. Environment Configuration Reference

| Variable | Description | Default |
|---|---|---|
| `ZENO_DB_HOST` | MySQL host | `localhost` |
| `ZENO_DB_PORT` | MySQL port | `3306` |
| `ZENO_DB_NAME` | Database name | `zeno_db` |
| `ZENO_DB_USERNAME` | Database username | `zeno` |
| `ZENO_DB_PASSWORD` | Database password | Empty |
| `ZENO_DB_POOL_SIZE` | HikariCP connection pool size | `10` |
| `ZENO_SERVER_PORT` | Backend server port | `8080` |
| `ZENO_FRONTEND_URL` | Frontend application URL | `http://localhost:5173` |
| `ZENO_CORS_ALLOWED_ORIGINS` | Allowed browser origins | `http://localhost:5173` |
| `ZENO_JWT_SECRET` | JWT signing secret (minimum 32 bytes) | Required |
| `ZENO_JWT_ISSUER` | JWT issuer | `zeno` |
| `ZENO_JWT_EXPIRATION_MINUTES` | Access token lifetime | `30` |
| `ZENO_BCRYPT_STRENGTH` | BCrypt work factor | `12` |
| `ZENO_STORAGE_ROOT` | Published website storage | `./storage/sites` |
| `ZENO_STAGING_ROOT` | Temporary deployment storage | `./storage/tmp` |
| `ZENO_MAX_UPLOAD_SIZE` | Maximum ZIP upload size | `10MB` |
| `ZENO_MAX_UPLOAD_REQUEST_SIZE` | Maximum multipart request size | `12MB` |
| `ZENO_MAX_EXTRACTED_SIZE` | Maximum extracted archive size | `50MB` |
| `ZENO_MAX_FILE_COUNT` | Maximum number of archive files | `500` |
| `ZENO_MAX_ARCHIVE_DEPTH` | Maximum archive path depth | `10` |
| `ZENO_HOSTED_CSP` | CSP policy for hosted websites | Configured restrictive policy |
| `ZENO_RATE_LIMIT_ENABLED` | Enable API rate limiting | `true` |
| `ZENO_RATE_LIMIT_AUTH_PER_MINUTE` | Authentication requests per minute per IP | `10` |
| `ZENO_RATE_LIMIT_UPLOAD_PER_MINUTE` | Upload requests per minute per IP | `5` |
| `VITE_API_BASE_URL` | Frontend API base URL | `http://localhost:8080` |

Storage paths are resolved relative to the backend working directory. The storage environment variables can override the default paths.

---

## 8. Production and Security Considerations

Before deploying Project Zeno to a production environment, consider the following recommendations:

1. Use HTTPS for the frontend, backend API, and hosted websites.
2. Restrict CORS to the exact frontend origin.
3. Serve uploaded websites from a separate origin or dedicated hostname to prevent uploaded scripts from accessing dashboard authentication tokens.
4. Configure and review the hosted website Content Security Policy.
5. Use strong database credentials and a least-privilege database account.
6. Keep all application secrets outside the source repository.
7. Replace in-memory token revocation and rate-limiting stores with shared storage, such as Redis, when deploying multiple backend instances.

**Scaling consideration:** The current token revocation store and rate limiter use in-memory storage. This implementation is suitable for a single backend instance. A shared store is recommended for distributed deployments.

---

## 9. Project Documentation

The `docs/` directory contains detailed technical documentation.

| Document | Description |
|---|---|
| `ARCHITECTURE.md` | System architecture, backend layers, frontend architecture, data model, deployment pipeline, storage design, and security architecture. |
| `DATABASE.md` | Database tables, columns, constraints, indexes, ownership rules, and migration workflow. |
| `API.md` | API endpoints, authentication, error responses, admin operations, website management, uploads, and static hosting. |
| `SECURITY.md` | Password security, JWT, authorization, upload validation, archive extraction, hosting security, and operational recommendations. |
| `INSTALLATION.md` | Prerequisites, MySQL configuration, environment setup, development startup, JAR execution, and troubleshooting. |
| `TESTING.md` | Backend and frontend test inventory, execution commands, test creation guidelines, and live verification procedures. |

---

## 10. Future Improvements

Potential areas for future development include:

- Custom domain support.
- HTTPS certificate automation.
- Deployment history and rollback management.
- CDN integration for static assets.
- Shared distributed rate limiting and token revocation.
- Usage analytics and bandwidth monitoring.
- Storage quotas and user subscription plans.
- Cloud storage integration.
- Multi-instance deployment support.

---

## 11. Conclusion

Project Zeno demonstrates how a complete static website hosting platform can be developed using modern Java and React technologies.

It combines secure user authentication, archive validation, safe file extraction, asynchronous deployment, versioned releases, and static content delivery in a single full-stack application.

The project focuses on practical backend engineering, application security, REST API development, frontend integration, automated testing, and deployment architecture.

**Built with Java, Spring Boot, React, and MySQL.**
