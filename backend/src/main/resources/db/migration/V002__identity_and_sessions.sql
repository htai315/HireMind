-- M1-01: identity, role and session storage.
-- The tables are created in dependency order. Every foreign key is RESTRICT so
-- account history cannot be removed accidentally while later modules reference it.

CREATE TABLE users (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email text NOT NULL,
    display_name text NOT NULL,
    email_verified_at timestamptz,
    state text NOT NULL DEFAULT 'UNVERIFIED',
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT users_email_uq UNIQUE (email),
    CONSTRAINT users_email_normalized_ck
        CHECK (email = lower(btrim(email)) AND email <> ''),
    CONSTRAINT users_state_ck
        CHECK (state IN ('UNVERIFIED', 'ACTIVE', 'LOCKED', 'CLOSED')),
    CONSTRAINT users_rev_ck CHECK (rev > 0)
);

CREATE TABLE roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL,
    title text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT roles_code_uq UNIQUE (code),
    CONSTRAINT roles_code_ck
        CHECK (code IN ('CANDIDATE', 'RECRUITER', 'ADMIN')),
    CONSTRAINT roles_rev_ck CHECK (rev > 0)
);

CREATE TABLE user_roles (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    role_id uuid NOT NULL,
    granted_by uuid,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT user_roles_user_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT user_roles_role_fk
        FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT,
    CONSTRAINT user_roles_granted_by_fk
        FOREIGN KEY (granted_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT user_roles_rev_ck CHECK (rev > 0)
);

CREATE TABLE auth_identities (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    provider text NOT NULL,
    subject text NOT NULL,
    password_hash text,
    linked_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT auth_identities_user_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT auth_identities_provider_subject_uq UNIQUE (provider, subject),
    CONSTRAINT auth_identities_user_provider_uq UNIQUE (user_id, provider),
    CONSTRAINT auth_identities_provider_ck
        CHECK (provider IN ('LOCAL', 'GOOGLE')),
    CONSTRAINT auth_identities_password_ck
        CHECK ((provider = 'LOCAL') = (password_hash IS NOT NULL)),
    CONSTRAINT auth_identities_rev_ck CHECK (rev > 0)
);

CREATE TABLE sessions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    token_hash text NOT NULL,
    active_role_id uuid,
    expires_at timestamptz NOT NULL,
    revoked_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT sessions_user_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT sessions_active_role_fk
        FOREIGN KEY (active_role_id) REFERENCES roles (id) ON DELETE RESTRICT,
    CONSTRAINT sessions_token_hash_uq UNIQUE (token_hash),
    CONSTRAINT sessions_expiry_ck CHECK (expires_at > created_at),
    CONSTRAINT sessions_rev_ck CHECK (rev > 0)
);

CREATE TABLE verification_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id uuid NOT NULL,
    purpose text NOT NULL,
    target_email text NOT NULL,
    token_hash text NOT NULL,
    expires_at timestamptz NOT NULL,
    consumed_at timestamptz,
    created_at timestamptz NOT NULL DEFAULT now(),
    rev bigint NOT NULL DEFAULT 1,
    CONSTRAINT verification_tokens_user_fk
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT verification_tokens_token_hash_uq UNIQUE (token_hash),
    CONSTRAINT verification_tokens_purpose_ck
        CHECK (purpose IN ('SIGNUP', 'RESET', 'LINK', 'WORK')),
    CONSTRAINT verification_tokens_expiry_ck
        CHECK (expires_at > created_at),
    CONSTRAINT verification_tokens_rev_ck CHECK (rev > 0)
);

CREATE UNIQUE INDEX ix_01_03_1
    ON user_roles (user_id, role_id)
    WHERE revoked_at IS NULL;
CREATE INDEX ix_01_03_2 ON user_roles (user_id);
CREATE INDEX ix_01_03_3 ON user_roles (role_id);
CREATE INDEX ix_01_03_4 ON user_roles (granted_by);
CREATE INDEX ix_01_05_5 ON sessions (expires_at);
CREATE INDEX ix_01_05_6 ON sessions (user_id);
CREATE INDEX ix_01_05_7 ON sessions (active_role_id);
CREATE INDEX ix_01_06_8 ON verification_tokens (expires_at);
CREATE INDEX ix_01_06_9 ON verification_tokens (user_id);
