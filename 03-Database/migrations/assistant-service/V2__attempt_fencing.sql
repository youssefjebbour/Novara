-- A response from an expired attempt cannot complete a newer retry or release its lease.
ALTER TABLE assistant_messages ADD COLUMN attempt_id CHAR(36);
ALTER TABLE assistant_limits ADD COLUMN active_attempt CHAR(36);
