-- ============================================================================
-- Project Zeno - initial database schema (MySQL 8)
-- Tables: users, websites, deployments
-- Timestamps are stored in UTC as DATETIME(6). The application always sets
-- created_at / updated_at explicitly; the database defaults are a safety net.
-- ============================================================================

CREATE TABLE users (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    username   VARCHAR(30)  NOT NULL,
    full_name  VARCHAR(100) NOT NULL,
    email      VARCHAR(254) NOT NULL,
    password   VARCHAR(100) NOT NULL,
    role       VARCHAR(20)  NOT NULL DEFAULT 'USER',
    created_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_users_username UNIQUE (username),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE websites (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    user_id           BIGINT       NOT NULL,
    project_name      VARCHAR(80)  NOT NULL,
    project_slug      VARCHAR(80)  NOT NULL,
    description       VARCHAR(500) NULL,
    deployment_status VARCHAR(20)  NOT NULL DEFAULT 'UPLOADING',
    storage_path      VARCHAR(255) NULL,
    entry_file        VARCHAR(120) NULL,
    created_at        DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_websites_user_slug UNIQUE (user_id, project_slug),
    CONSTRAINT fk_websites_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT chk_websites_status CHECK (
        deployment_status IN ('UPLOADING', 'VALIDATING', 'EXTRACTING', 'DEPLOYING', 'PUBLISHED', 'FAILED')
    ),
    INDEX idx_websites_user_status (user_id, deployment_status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;

CREATE TABLE deployments (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    website_id         BIGINT       NOT NULL,
    deployment_version INT          NOT NULL,
    status             VARCHAR(20)  NOT NULL DEFAULT 'UPLOADING',
    uploaded_at        DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    deployed_at        DATETIME(6)  NULL,
    file_count         INT          NOT NULL DEFAULT 0,
    total_size         BIGINT       NOT NULL DEFAULT 0,
    error_message      VARCHAR(500) NULL,
    created_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at         DATETIME(6)  NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_deployments_website_version UNIQUE (website_id, deployment_version),
    CONSTRAINT fk_deployments_website FOREIGN KEY (website_id) REFERENCES websites (id),
    CONSTRAINT chk_deployments_status CHECK (
        status IN ('UPLOADING', 'VALIDATING', 'EXTRACTING', 'DEPLOYING', 'PUBLISHED', 'FAILED')
    ),
    CONSTRAINT chk_deployments_counts CHECK (file_count >= 0 AND total_size >= 0),
    INDEX idx_deployments_status (status),
    INDEX idx_deployments_uploaded_at (uploaded_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;
