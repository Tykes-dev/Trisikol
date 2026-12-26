ALTER TABLE app_users ADD COLUMN avatar_updated_at TIMESTAMP NULL;
CREATE TABLE account_avatars (
    account_id BIGINT PRIMARY KEY,
    image_data BLOB NOT NULL,
    FOREIGN KEY (account_id) REFERENCES app_users(id)
);
