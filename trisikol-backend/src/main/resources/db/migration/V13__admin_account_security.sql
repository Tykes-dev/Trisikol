ALTER TABLE app_users ADD COLUMN password_change_required BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE app_users ADD COLUMN temporary_password_expires_at TIMESTAMP NULL;
CREATE TABLE account_security_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_id BIGINT NOT NULL,
    target_id BIGINT NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    reason VARCHAR(250) NOT NULL,
    occurred_at TIMESTAMP NOT NULL,
    FOREIGN KEY (actor_id) REFERENCES app_users(id),
    FOREIGN KEY (target_id) REFERENCES app_users(id)
);
CREATE INDEX ix_account_security_target ON account_security_events(target_id, id);
