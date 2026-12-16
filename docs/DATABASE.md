# Project Zeno - Database Schema

Database: **MySQL 8** (developed and verified against MySQL 8.4), schema `zeno_db`,
engine InnoDB, charset `utf8mb4`, collation `utf8mb4_unicode_ci`.

The schema is owned by **Flyway**. Migrations live in
`backend/src/main/resources/db/migration/` and run automatically on backend
startup. Hibernate is configured with `ddl-auto: validate`, so the application
refuses to start if the entities and the migrated schema disagree.

| Migration | Purpose |
| --------- | ------- |
| `V1__init_schema.sql` | Creates `users`, `websites`, `deployments` with constraints and indexes |
| `V2__add_user_token_version.sql` | Adds `users.token_version` (credential generation counter used to invalidate all JWTs on password change) |

## Entity relationship diagram

```
users (1) ──────< (N) websites (1) ──────< (N) deployments
   id                   id                         id
   username (UQ)        user_id (FK)               website_id (FK)
   email (UQ)           project_slug               deployment_version
   ...                  (UQ with user_id)          status, counters, ...
```

- One **user** owns many **websites**.
- One **website** has many **deployments** (releases); each upload creates the
  next `deployment_version` (1, 2, 3, ...).
- A website's slug is unique **per owner** (`uk_websites_user_slug`), because
  hosting URLs are namespaced by username: `/sites/{username}/{project_slug}/`.
- Foreign keys are `RESTRICT` (no `ON DELETE CASCADE`). The service layer
  deletes a website's deployments explicitly and then the website itself inside
  one transaction, which behaves identically on MySQL and on the H2 test
  database.

## Conventions

- **Primary keys:** `BIGINT AUTO_INCREMENT`, mapped as `Long`.
- **Timestamps:** `DATETIME(6)`, stored in UTC (`hibernate.jdbc.time_zone=UTC`),
  mapped as `java.time.Instant`. `created_at` / `updated_at` are set by JPA
  lifecycle callbacks (`@PrePersist` / `@PreUpdate`); the column defaults
  (`CURRENT_TIMESTAMP(6)`, `ON UPDATE CURRENT_TIMESTAMP(6)`) are only a safety
  net for manual SQL.
- **Enums:** stored as `VARCHAR(20)` strings (`EnumType.STRING`) with `CHECK`
  constraints listing the allowed values. This keeps the data readable and safe
  against enum reordering.
- **Uniqueness:** usernames and emails are unique. The application normalises
  both to lowercase before saving, so the case-insensitive MySQL collation and
  the normalisation reinforce each other.

## Tables

### `users`

| Column | Type | Null | Default | Notes |
| ------ | ---- | ---- | ------- | ----- |
| `id` | `BIGINT` | no | auto increment | Primary key |
| `username` | `VARCHAR(30)` | no | | Unique (`uk_users_username`); lowercase, `[a-z0-9_]`, starts with a letter |
| `full_name` | `VARCHAR(100)` | no | | Display name |
| `email` | `VARCHAR(254)` | no | | Unique (`uk_users_email`); lowercase |
| `password` | `VARCHAR(100)` | no | | BCrypt hash only (60 chars at strength 12) - never plaintext, never returned by the API |
| `token_version` | `INT` | no | `0` | Embedded in every JWT (`tv` claim); incremented when the password changes so all older tokens are rejected immediately |
| `role` | `VARCHAR(20)` | no | `'USER'` | `USER` or `ADMIN` (`chk_users_role`) |
| `created_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6)` | |
| `updated_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6) ON UPDATE ...` | |

### `websites`

| Column | Type | Null | Default | Notes |
| ------ | ---- | ---- | ------- | ----- |
| `id` | `BIGINT` | no | auto increment | Primary key |
| `user_id` | `BIGINT` | no | | Owner; FK `fk_websites_user` -> `users(id)` |
| `project_name` | `VARCHAR(80)` | no | | Human-readable name |
| `project_slug` | `VARCHAR(80)` | no | | URL segment; lowercase `[a-z0-9-]`; unique per owner |
| `description` | `VARCHAR(500)` | yes | `NULL` | Optional description |
| `deployment_status` | `VARCHAR(20)` | no | `'UPLOADING'` | Status of the latest deployment (`chk_websites_status`) |
| `storage_path` | `VARCHAR(255)` | yes | `NULL` | **Internal only.** Active release directory relative to the storage root, e.g. `jane/portfolio/releases/v2`. Never returned by the API |
| `entry_file` | `VARCHAR(120)` | yes | `NULL` | Entry document relative to the release directory (`index.html`) |
| `created_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6)` | |
| `updated_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6) ON UPDATE ...` | |

**Constraints and indexes**

- `PRIMARY KEY (id)`
- `UNIQUE uk_websites_user_slug (user_id, project_slug)` - also serves lookups
  by owner and the FK.
- `INDEX idx_websites_user_status (user_id, deployment_status)` - dashboard
  counts and filtered listings.
- `CHECK chk_websites_status` - one of `UPLOADING`, `VALIDATING`, `EXTRACTING`,
  `DEPLOYING`, `PUBLISHED`, `FAILED`.

`deployment_status` always mirrors the status of the website's newest
deployment (including `FAILED`). For a failed **first** upload the website stays
listed with status `FAILED` so the user can see what went wrong; `storage_path`
remains `NULL` and nothing is served. If a later re-deployment fails, the
status becomes `FAILED` and the failed deployment's `error_message` explains
why, but `storage_path` and `entry_file` still point at the previously
published release and the hosted site stays live. The hosted URL is switched on
`storage_path`, never on `deployment_status`, so a failed upload never takes a
live site offline.

### `deployments`

| Column | Type | Null | Default | Notes |
| ------ | ---- | ---- | ------- | ----- |
| `id` | `BIGINT` | no | auto increment | Primary key |
| `website_id` | `BIGINT` | no | | FK `fk_deployments_website` -> `websites(id)` |
| `deployment_version` | `INT` | no | | 1, 2, 3, ... per website |
| `status` | `VARCHAR(20)` | no | `'UPLOADING'` | Deployment lifecycle (`chk_deployments_status`) |
| `uploaded_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6)` | When the upload was accepted |
| `deployed_at` | `DATETIME(6)` | yes | `NULL` | Set when the release becomes `PUBLISHED` |
| `file_count` | `INT` | no | `0` | Number of files in the release |
| `total_size` | `BIGINT` | no | `0` | Total uncompressed size in bytes |
| `error_message` | `VARCHAR(500)` | yes | `NULL` | Safe, user-facing reason when `FAILED` (no stack traces or paths) |
| `created_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6)` | |
| `updated_at` | `DATETIME(6)` | no | `CURRENT_TIMESTAMP(6) ON UPDATE ...` | |

**Constraints and indexes**

- `PRIMARY KEY (id)`
- `UNIQUE uk_deployments_website_version (website_id, deployment_version)` -
  guarantees a version number is allocated once; also serves the FK.
- `INDEX idx_deployments_status (status)` - startup recovery of interrupted
  deployments.
- `INDEX idx_deployments_uploaded_at (uploaded_at)` - recent-activity ordering.
- `CHECK chk_deployments_counts` - `file_count >= 0` and `total_size >= 0`.

## Ownership and access rules

- Every website stores its owner in `user_id`. The API never accepts a user id
  from the client: services derive it from the JWT principal and use
  owner-scoped repository methods (`findByIdAndUserId`,
  `existsByUserIdAndProjectSlug`, ...).
- Public hosting resolves `(username, project_slug)` and serves the site only
  when `storage_path` points to a real release directory (a failed
  re-deployment leaves `storage_path` untouched, so the previous release stays
  live). Websites that never published have `storage_path = NULL` and return
  404.
- `deployment_status` on `websites` is a denormalised mirror of the newest
  deployment's status, kept in sync by `DeploymentStateService` in the same
  transaction as the deployment row; it powers dashboard counts and status
  filters.
- Deleting a website: `DeploymentRepository.deleteAllByWebsiteId(id)` first,
  then `WebsiteRepository.delete(website)` - both inside one `@Transactional`
  service method. Stored files are removed only after the transaction commits.

## Flyway and testing

- **Production / MySQL:** Flyway applies all pending migrations (`V1`, `V2`, ...)
  in version order on startup, then Hibernate validates the mapping
  (`ddl-auto: validate`).
- **Automated tests:** run on in-memory H2 in MySQL compatibility mode with
  Flyway disabled and `ddl-auto: create-drop`. Hibernate generates the schema
  from the entity annotations, which mirror the Flyway migration (same table,
  column and constraint names).
- **Adding a migration:** never edit an applied migration. Add the next numbered
  file (for example `V3__description.sql`) and update the entities and this
  document.

## Maintaining the schema

To inspect the live schema:

```sql
USE zeno_db;
SHOW TABLES;
SHOW CREATE TABLE users;
SHOW CREATE TABLE websites;
SHOW CREATE TABLE deployments;
SELECT version, description, success, installed_on FROM flyway_schema_history;
```

To grant the application user access (run as an administrator):

```sql
CREATE DATABASE zeno_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER 'zeno'@'localhost' IDENTIFIED BY '<strong-password>';
GRANT ALL PRIVILEGES ON zeno_db.* TO 'zeno'@'localhost';
```
