-- Owner tooling only: no public HTTP reset or test-seeding endpoint.
CREATE TABLE portfolio_test_accounts (
    seed_key VARCHAR(32) PRIMARY KEY,
    account_id BIGINT NOT NULL UNIQUE,
    CONSTRAINT fk_test_account FOREIGN KEY (account_id) REFERENCES app_users(id)
);

CREATE TABLE owner_account_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    account_id BIGINT NOT NULL,
    event_type VARCHAR(50) NOT NULL,
    actor VARCHAR(50) NOT NULL,
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_owner_event_account FOREIGN KEY (account_id) REFERENCES app_users(id)
);
CREATE INDEX ix_owner_event_account ON owner_account_events(account_id, id);
