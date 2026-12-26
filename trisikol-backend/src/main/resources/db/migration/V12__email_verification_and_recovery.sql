ALTER TABLE app_users ADD COLUMN verified_email VARCHAR(254) NULL;
ALTER TABLE app_users ADD COLUMN pending_email VARCHAR(254) NULL;
ALTER TABLE app_users ADD COLUMN email_verified_at TIMESTAMP NULL;
ALTER TABLE app_users ADD COLUMN email_verification_required BOOLEAN NOT NULL DEFAULT FALSE;
CREATE UNIQUE INDEX uq_app_users_verified_email ON app_users(verified_email);
CREATE TABLE account_email_tokens (
    token_hash VARCHAR(64) PRIMARY KEY,
    account_id BIGINT NOT NULL,
    purpose VARCHAR(16) NOT NULL,
    email_address VARCHAR(254) NOT NULL,
    credential_version BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL,
    expires_at TIMESTAMP NOT NULL,
    used_at TIMESTAMP NULL,
    FOREIGN KEY (account_id) REFERENCES app_users(id),
    UNIQUE (account_id, purpose)
);
