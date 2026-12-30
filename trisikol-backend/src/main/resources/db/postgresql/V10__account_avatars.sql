ALTER TABLE app_users ADD COLUMN avatar_updated_at TIMESTAMPTZ NULL;
CREATE TABLE account_avatars (
    account_id BIGINT PRIMARY KEY,
    image_data BYTEA NOT NULL,
    FOREIGN KEY (account_id) REFERENCES app_users(id)
);
