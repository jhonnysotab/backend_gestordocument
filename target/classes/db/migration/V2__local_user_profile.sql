ALTER TABLE app_users ALTER COLUMN google_sub DROP NOT NULL;
ALTER TABLE app_users ADD COLUMN last_name VARCHAR(255);
ALTER TABLE app_users ADD COLUMN age INTEGER;
ALTER TABLE app_users ADD COLUMN password_hash VARCHAR(255);
ALTER TABLE app_users ADD CONSTRAINT chk_app_users_age CHECK (age IS NULL OR (age BETWEEN 1 AND 120));
CREATE UNIQUE INDEX uq_app_users_email ON app_users (lower(email));
