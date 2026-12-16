# Project Zeno - API Reference

Base URL (local development): `http://localhost:8080`

> Covers authentication, admin, website management, dashboard, ZIP upload,
> deployment history/status and the public static hosting endpoint.

## Conventions

- All request and response bodies are JSON (`Content-Type: application/json`),
  except the multipart ZIP upload (`multipart/form-data`).
- Timestamps are ISO-8601 UTC instants (for example `2026-12-16T14:53:05.586Z`).
- Authenticated endpoints expect `Authorization: Bearer <accessToken>`.
- Successful responses use one envelope:

  ```json
  {
    "success": true,
    "message": "Signed in successfully.",
    "data": { },
    "timestamp": "2026-12-16T14:53:05.586Z"
  }
  ```

  `data` is omitted when it is `null` (for example logout).

- Error responses use one envelope and never include stack traces, SQL messages
  or filesystem paths:

  ```json
  {
    "success": false,
    "code": "VALIDATION_FAILED",
    "message": "Please correct the highlighted fields.",
    "fieldErrors": { "password": "Password must be 8-64 characters ..." },
    "path": "/api/auth/register",
    "timestamp": "2026-12-16T14:53:05.586Z"
  }
  ```

  `fieldErrors` is omitted when there are no per-field messages.

### Error codes

| HTTP | `code` | Meaning |
| ---- | ------ | ------- |
| 400 | `VALIDATION_FAILED` | Request body failed Bean Validation; see `fieldErrors` |
| 400 | `BAD_REQUEST` | Malformed JSON or invalid parameter (for example an unknown sort field or status filter) |
| 400 | `INVALID_UPLOAD` | Malformed multipart request or empty upload |
| 400 | `INVALID_CURRENT_PASSWORD` | `currentPassword` does not match the account password |
| 400 | `PASSWORD_UNCHANGED` | New password equals the current password |
| 401 | `UNAUTHENTICATED` | Missing, invalid, expired, revoked or version-stale token |
| 401 | `INVALID_CREDENTIALS` | Wrong username/email or password at login |
| 403 | `ACCESS_DENIED` | Authenticated but lacking the required role |
| 404 | `NOT_FOUND` | Unknown endpoint, or a website/deployment that does not exist or belongs to another account |
| 405 | `METHOD_NOT_ALLOWED` | HTTP method not supported by the endpoint |
| 409 | `USERNAME_TAKEN` / `EMAIL_TAKEN` | Registration conflicts with an existing account |
| 409 | `SLUG_TAKEN` | The caller already has a website with that slug; see `fieldErrors.projectSlug` |
| 409 | `DEPLOYMENT_IN_PROGRESS` | A deployment for the target website is already running |
| 409 | `CONFLICT` | Other data-integrity conflict |
| 413 | `PAYLOAD_TOO_LARGE` | Upload exceeds `ZENO_MAX_UPLOAD_SIZE` / `ZENO_MAX_UPLOAD_REQUEST_SIZE` |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Content type not supported |
| 429 | `RATE_LIMIT_EXCEEDED` | Too many requests; see the `Retry-After` header (seconds) |
| 500 | `INTERNAL_ERROR` | Unexpected server error (details only in server logs) |

## Validation rules

- **Full name:** 2-100 characters; letters (Unicode), spaces, apostrophes,
  hyphens and periods.
- **Username:** 3-30 characters, starts with a letter, letters/digits/underscores
  only. Stored lowercase and used in hosting URLs.
- **Email:** valid email address, at most 254 characters. Stored lowercase.
- **Password:** 8-64 characters with at least one uppercase letter, one lowercase
  letter, one digit and one special character (non-alphanumeric, non-whitespace).

## Authentication endpoints

### `POST /api/auth/register` - public, rate limited

Creates an account, stores a BCrypt hash and immediately signs the user in.

Request:

```json
{
  "fullName": "Jane Doe",
  "username": "jane_doe",
  "email": "jane@example.com",
  "password": "Str0ng!Pass1"
}
```

Response `201 Created`:

```json
{
  "success": true,
  "message": "Account created successfully.",
  "data": {
    "accessToken": "<jwt>",
    "tokenType": "Bearer",
    "expiresAt": "2026-12-16T15:23:05Z",
    "user": {
      "id": 1,
      "username": "jane_doe",
      "fullName": "Jane Doe",
      "email": "jane@example.com",
      "role": "USER",
      "createdAt": "2026-12-16T14:53:05Z"
    }
  },
  "timestamp": "2026-12-16T14:53:05Z"
}
```

Errors: `400 VALIDATION_FAILED`, `409 USERNAME_TAKEN`, `409 EMAIL_TAKEN`,
`429 RATE_LIMIT_EXCEEDED`.

### `POST /api/auth/login` - public, rate limited

`identifier` may be the username or the email address (case-insensitive,
trimmed).

Request:

```json
{ "identifier": "jane@example.com", "password": "Str0ng!Pass1" }
```

Response `200 OK`: same `data` shape as register (`accessToken`, `tokenType`,
`expiresAt`, `user`).

Errors: `400 VALIDATION_FAILED`, `401 INVALID_CREDENTIALS` (identical message for
unknown account and wrong password), `429 RATE_LIMIT_EXCEEDED`.

### `POST /api/auth/logout` - bearer, not rate limited

Revokes the presented token's `jti` until its natural expiry. Other sessions
(other tokens) stay valid.

Response `200 OK`:

```json
{ "success": true, "message": "Signed out successfully.", "timestamp": "..." }
```

Errors: `401 UNAUTHENTICATED` (including replaying an already revoked token).

### `GET /api/auth/me` - bearer

Returns the current account profile (fresh from the database).

Response `200 OK`: `data` is a `user` object as shown in register.

Errors: `401 UNAUTHENTICATED`.

### `PUT /api/auth/change-password` - bearer, rate limited

Request:

```json
{ "currentPassword": "Str0ng!Pass1", "newPassword": "N3w!Password2" }
```

On success the password hash is replaced and `users.token_version` is
incremented, so **every** token issued before the change (including the caller's
current token) is rejected immediately. The client must sign in again with the
new password.

Response `200 OK`:

```json
{
  "success": true,
  "message": "Password changed successfully. Please sign in again.",
  "timestamp": "..."
}
```

Errors: `400 VALIDATION_FAILED`, `400 INVALID_CURRENT_PASSWORD`,
`400 PASSWORD_UNCHANGED`, `401 UNAUTHENTICATED`, `429 RATE_LIMIT_EXCEEDED`.

## Admin endpoints

### `GET /api/admin/users?page=0&size=20` - bearer, `ADMIN` role

Paginated user list ordered by id ascending. `page` is clamped to `>= 0` and
`size` to `1..100`.

Response `200 OK`:

```json
{
  "success": true,
  "message": "Users retrieved.",
  "data": {
    "content": [
      { "id": 1, "username": "jane_doe", "fullName": "Jane Doe", "email": "jane@example.com", "role": "USER", "createdAt": "..." }
    ],
    "page": 0, "size": 20, "totalElements": 1, "totalPages": 1, "first": true, "last": true
  },
  "timestamp": "..."
}
```

Errors: `401 UNAUTHENTICATED`, `403 ACCESS_DENIED` for non-admin users.
To promote a user to admin during development, run the SQL snippet in
`docs/DATABASE.md`.

## Website endpoints

All website endpoints require a bearer token. Every lookup is scoped to the
authenticated account: a website that does not exist **or belongs to somebody
else** returns `404 NOT_FOUND`, so the API never reveals other users' ids.

### Shared response shapes

`WebsiteResponse`:

```json
{
  "id": 12,
  "projectName": "My Portfolio",
  "projectSlug": "my-portfolio",
  "description": "A short description",
  "status": "PUBLISHED",
  "url": "/sites/jane_doe/my-portfolio/",
  "entryFile": "index.html",
  "createdAt": "2026-12-16T14:53:05Z",
  "updatedAt": "2026-12-16T14:53:05Z"
}
```

- `status` is the website's deployment status (`UPLOADING`, `VALIDATING`,
  `EXTRACTING`, `DEPLOYING`, `PUBLISHED`, `FAILED`) and mirrors its latest
  deployment.
- `url` is the hosted path on the backend origin (`/sites/<username>/<slug>/`).
  The frontend prefixes it with the API base URL. Internal fields such as
  `storagePath` are never returned. `null` fields are omitted from JSON.

`DeploymentResponse`:

```json
{
  "id": 34,
  "deploymentVersion": 2,
  "status": "PUBLISHED",
  "uploadedAt": "2026-12-16T14:53:05Z",
  "deployedAt": "2026-12-16T14:53:07Z",
  "fileCount": 24,
  "totalSize": 482113,
  "errorMessage": null,
  "active": true
}
```

`active` is `true` only for the release currently being served (the newest
`PUBLISHED` deployment that `websites.storage_path` points to).

### `GET /api/websites` - bearer

Paginated list of the caller's websites, newest updated first.

| Query | Default | Notes |
| ----- | ------- | ----- |
| `page` | `0` | Negative values are clamped to `0` |
| `size` | `12` | `<= 0` falls back to the default; values above `50` are clamped to `50` |
| `search` | - | Case-insensitive substring match on name, slug and description; `%` and `_` are matched literally; longer than 100 characters -> `400 BAD_REQUEST` |
| `status` | all | One of the six deployment statuses, or `ALL`; invalid values -> `400 BAD_REQUEST` |
| `sort` | `updatedAt,desc` | Field whitelist: `updatedAt`, `createdAt`, `projectName`/`name`, `projectSlug`/`slug`, `deploymentStatus`/`status`; optional `,asc` or `,desc`; `id desc` is always the tiebreaker |

Response `200 OK`: `data` is a `PageResponse<WebsiteResponse>`:

```json
{
  "content": [ { "id": 12, "projectName": "My Portfolio", "projectSlug": "my-portfolio", "...": "..." } ],
  "page": 0,
  "size": 12,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

Message: `Websites retrieved.`

### `GET /api/websites/{id}` - bearer, owner

Response `200 OK`: `data` is a `WebsiteResponse`. Message: `Website retrieved.`

Errors: `401 UNAUTHENTICATED`, `404 NOT_FOUND`.

### `PUT /api/websites/{id}` - bearer, owner

Request:

```json
{
  "projectName": "Ada Portfolio",
  "projectSlug": "ada-portfolio",
  "description": "Updated description"
}
```

- `projectName`: 2-80 characters after trimming.
- `projectSlug`: required, `^[A-Za-z0-9][A-Za-z0-9-]{1,58}[A-Za-z0-9]$`; stored
  lowercase and must be unique per account.
- `description`: optional, at most 500 characters; blank is stored as `null`.

Changing the slug moves the stored release tree to the new directory so the
hosted URL keeps working; if the database update fails the directory move is
rolled back.

Response `200 OK`: `data` is the updated `WebsiteResponse`. Message:
`Website updated.`

Errors: `400 VALIDATION_FAILED`, `401 UNAUTHENTICATED`, `404 NOT_FOUND`,
`409 SLUG_TAKEN`.

### `DELETE /api/websites/{id}` - bearer, owner

Deletes the website, all of its deployment rows and, after the transaction
commits, the whole release tree from storage.

Response `200 OK`:

```json
{ "success": true, "message": "Website deleted successfully.", "timestamp": "..." }
```

Errors: `401 UNAUTHENTICATED`, `404 NOT_FOUND`.

### `GET /api/websites/{id}/deployments` - bearer, owner

All deployments of the website, newest version first.

Response `200 OK`: `data` is an array of `DeploymentResponse`. Message:
`Deployments retrieved.`

### `GET /api/websites/{id}/status` - bearer, owner

Lightweight endpoint polled by the frontend while a deployment runs.

```json
{
  "websiteId": 12,
  "status": "FAILED",
  "activeVersion": 2,
  "live": true,
  "latestDeployment": {
    "id": 35,
    "deploymentVersion": 3,
    "status": "FAILED",
    "uploadedAt": "2026-12-16T15:02:11Z",
    "fileCount": null,
    "totalSize": null,
    "errorMessage": "Missing index.html at the archive root. Place index.html at the top level of the ZIP.",
    "active": false
  }
}
```

- `status`: status of the latest deployment (or the website status when no
  deployment exists yet).
- `activeVersion`: version of the release currently served, or `null`.
- `live`: `true` while a published release is being served. It stays `true`
  when a later re-deployment fails, so the previous release remains online.
- `latestDeployment`: newest `DeploymentResponse`, or omitted when none exists.

Message: `Deployment status retrieved.`

## Upload endpoint

### `POST /api/websites/upload` - bearer, rate limited (`upload` bucket)

`Content-Type: multipart/form-data`. Accepts a ZIP archive, stores it in a
private staging area, creates the website/deployment rows and returns
`202 Accepted` immediately. Validation, extraction and publishing run
asynchronously; poll `GET /api/websites/{id}/status` for progress.

| Part | Required | Notes |
| ---- | -------- | ----- |
| `file` | yes | `.zip` file, non-empty, at most `ZENO_MAX_UPLOAD_SIZE` (default 10 MB); the whole request is capped by `ZENO_MAX_UPLOAD_REQUEST_SIZE` (default 12 MB) |
| `projectName` | new website only | 2-80 characters after trimming |
| `projectSlug` | no | Optional for new websites. When omitted or blank a slug is generated from `projectName` (with `-2`, `-3`, ... suffixes on collision). Must match the slug pattern when provided |
| `description` | no | At most 500 characters |
| `websiteId` | redeploy only | Id of one of the caller's websites. When present a new version is deployed and the metadata parts are ignored |

When `websiteId` is absent a new website is created with status `UPLOADING`.
When it is present the website must belong to the caller, no other deployment
of that website may be running (`409 DEPLOYMENT_IN_PROGRESS`), and the new
version number is `max(version) + 1`.

Response `202 Accepted`:

```json
{
  "success": true,
  "message": "Upload accepted. The website is being processed.",
  "data": {
    "websiteId": 12,
    "deploymentId": 34,
    "deploymentVersion": 1,
    "status": "UPLOADING",
    "url": "/sites/jane_doe/my-portfolio/"
  },
  "timestamp": "2026-12-16T14:53:05Z"
}
```

Errors:

- `400 VALIDATION_FAILED` - `fieldErrors.file` (`Choose a ZIP file to upload.`,
  `Only .zip archives are accepted.`), `fieldErrors.projectName`,
  `fieldErrors.projectSlug`, `fieldErrors.description`.
- `400 INVALID_UPLOAD` - malformed multipart request, missing part or empty
  file stream.
- `401 UNAUTHENTICATED`.
- `404 NOT_FOUND` - `websiteId` does not exist or belongs to another account.
- `409 SLUG_TAKEN` - explicit `projectSlug` already used by this account.
- `409 DEPLOYMENT_IN_PROGRESS` - the target website already has a deployment
  in `UPLOADING`, `VALIDATING`, `EXTRACTING` or `DEPLOYING`.
- `413 PAYLOAD_TOO_LARGE` - archive or multipart request exceeds the limit.
- `429 RATE_LIMIT_EXCEEDED` - upload bucket exceeded; see `Retry-After`.

**Archive problems are not HTTP errors.** Once the upload is accepted, the
asynchronous pipeline inspects the archive:

1. `VALIDATING` - central-directory inspection of every entry (path safety,
   depth, symlink/special-file bits, extension allow-list, nested archives,
   executable extensions and magic bytes, declared and actual inflated sizes,
   entry count, duplicate/conflicting paths, root `index.html`).
2. `EXTRACTING` - second pass streaming entries into a fresh staging directory
   with path confinement, `CREATE_NEW` (no overwrites), running size/count
   limits and a root `index.html` check.
3. `DEPLOYING` - the verified directory is moved to
   `<username>/<slug>/releases/v<version>` and the release becomes active.
4. `PUBLISHED` - the website now serves the new release.
5. `FAILED` - any rejection or error; the deployment's `errorMessage` carries a
   safe, user-facing reason (for example `Missing index.html at the archive
   root...`, `Rejected file "bin/tool.exe": executable files are not allowed
   (.exe).`, `The extracted contents exceed the maximum allowed size of 50 MB.`).
   On a failed re-deployment the previously published release stays live.

If the server restarts while a deployment is in flight, startup recovery marks
it `FAILED` with `The deployment was interrupted by a server restart. Please
upload the archive again.`

## Dashboard endpoint

### `GET /api/dashboard` - bearer

Aggregated overview for the signed-in account.

```json
{
  "success": true,
  "message": "Dashboard retrieved.",
  "data": {
    "totalWebsites": 4,
    "publishedWebsites": 2,
    "failedWebsites": 1,
    "inProgressWebsites": 1,
    "recentDeployments": [
      {
        "deploymentId": 34,
        "websiteId": 12,
        "projectName": "My Portfolio",
        "projectSlug": "my-portfolio",
        "version": 2,
        "status": "PUBLISHED",
        "uploadedAt": "2026-12-16T14:53:05Z",
        "deployedAt": "2026-12-16T14:53:07Z"
      }
    ]
  },
  "timestamp": "..."
}
```

- `publishedWebsites` / `failedWebsites` count websites whose current status is
  `PUBLISHED` / `FAILED`; `inProgressWebsites` is the remainder.
- `recentDeployments` holds up to 5 deployments across all of the caller's
  websites, newest first.

## Static hosting endpoint (public)

### `GET /sites/{username}/{projectSlug}` and `GET /sites/{username}/{projectSlug}/{*path}`

No authentication. Serves files from the website's active release only.

- `/sites/{username}/{projectSlug}` (no trailing slash) answers `302 Found` with
  `Location: /sites/{username}/{projectSlug}/`.
- `/sites/{username}/{projectSlug}/` and directory paths resolve to the
  website's entry file (root) or `index.html` in that directory (case-insensitive).
  There is no SPA fallback: unknown files return 404.
- Unknown usernames/slugs, websites without a published release and unsafe
  paths (`.` / `..` segments, backslashes, colons, control characters, encoded
  traversal) return a plain empty `404 Not Found`.
- Content types come from an explicit allow-list (HTML, CSS, JS, JSON, images,
  fonts, media, PDF, WASM, text formats) with `application/octet-stream` as the
  fallback for allow-listed extensions without a mapped type.

Every hosted file response carries hardening headers:

```
X-Content-Type-Options: nosniff
Referrer-Policy: no-referrer
X-Frame-Options: DENY
Content-Security-Policy: <ZENO_HOSTED_CSP, restrictive default>
Cross-Origin-Resource-Policy: same-origin
Permissions-Policy: camera=(), microphone=(), geolocation=()
Cache-Control: no-cache
```

The default CSP is
`default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; font-src 'self' data:; media-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'`.

## Token format

JWT signed with HMAC-SHA using `ZENO_JWT_SECRET` (at least 32 bytes; JJWT
selects HS256, HS384 or HS512 from the key length).

| Claim | Meaning |
| ----- | ------- |
| `sub` | User id |
| `username` | Canonical lowercase username |
| `role` | `USER` or `ADMIN` |
| `tv` | Token version (must equal `users.token_version`) |
| `jti` | Unique token id used for logout revocation |
| `iss` | Issuer (`ZENO_JWT_ISSUER`, default `zeno`) |
| `iat`, `exp` | Issue and expiry times |

Tokens are invalid when malformed, signed with another key, from another issuer,
expired, revoked via logout, or stale because the password changed or the
account was deleted. Role checks always use the current database role, not the
`role` claim.
