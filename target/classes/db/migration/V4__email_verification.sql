ALTER TABLE app_users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE app_users ADD COLUMN verification_token_hash VARCHAR(64);
ALTER TABLE app_users ADD COLUMN verification_expires_at TIMESTAMPTZ;

-- Las cuentas que ya existen al migrar conservan su acceso; las altas nuevas deben verificar su email.
UPDATE app_users SET email_verified = TRUE;

CREATE UNIQUE INDEX uq_app_users_verification_token
    ON app_users (verification_token_hash)
    WHERE verification_token_hash IS NOT NULL;
