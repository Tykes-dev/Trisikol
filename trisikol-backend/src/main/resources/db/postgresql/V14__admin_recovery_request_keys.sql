-- Nullable for historical/non-request audit events. Never stores temporary passwords.
ALTER TABLE account_security_events ADD COLUMN request_key VARCHAR(36) NULL;
CREATE UNIQUE INDEX uq_account_security_request ON account_security_events(actor_id, request_key);
