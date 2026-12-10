ALTER TABLE users
    ADD COLUMN active TINYINT(1) NOT NULL DEFAULT 1 AFTER role,
    ADD INDEX idx_users_active (active);
