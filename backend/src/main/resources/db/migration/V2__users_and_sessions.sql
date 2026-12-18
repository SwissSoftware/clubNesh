-- Users, roles per club, sessions, one-time links and login attempts (task 3.1, design decision 3).
-- Accounts are global (one person may have roles in several clubs); roles belong to a club.

CREATE TABLE app_user (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	email text NOT NULL CHECK (email = lower(email) AND position('@' IN email) > 1),
	display_name text,
	-- Argon2id; NULL until the invitation is accepted.
	password_hash text,
	platform_operator boolean NOT NULL DEFAULT false,
	created_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX app_user_email ON app_user (email);

CREATE TABLE user_club_role (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
	role text NOT NULL CHECK (role IN ('ADMIN', 'TREASURER', 'TRAINER')),
	granted_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (club_id, user_id, role)
);
CREATE INDEX user_club_role_user ON user_club_role (user_id);

ALTER TABLE user_club_role ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_club_role FORCE ROW LEVEL SECURITY;
CREATE POLICY user_club_role_tenant ON user_club_role TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
-- The platform role reads the roles of a user before a club is chosen (login, X-Club-Id check).
CREATE POLICY user_club_role_platform ON user_club_role TO clubnesh_platform
	USING (true) WITH CHECK (true);
GRANT SELECT, INSERT, DELETE ON user_club_role TO clubnesh_app;
GRANT SELECT, INSERT, DELETE ON user_club_role TO clubnesh_platform;

-- Inside a club, the runtime role sees only users with a role in that club.
ALTER TABLE app_user ENABLE ROW LEVEL SECURITY;
ALTER TABLE app_user FORCE ROW LEVEL SECURITY;
CREATE POLICY app_user_tenant ON app_user TO clubnesh_app
	USING (EXISTS (SELECT 1 FROM user_club_role r WHERE r.user_id = app_user.id AND r.club_id = app_club_id()));
CREATE POLICY app_user_platform ON app_user TO clubnesh_platform
	USING (true) WITH CHECK (true);
GRANT SELECT ON app_user TO clubnesh_app;
GRANT SELECT, INSERT, UPDATE ON app_user TO clubnesh_platform;

-- Opaque session tokens: only the SHA-256 hash is stored; valid for 30 days after the last use.
CREATE TABLE session (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
	token_hash bytea NOT NULL UNIQUE,
	created_at timestamptz NOT NULL,
	last_used_at timestamptz NOT NULL,
	revoked_at timestamptz
);
CREATE INDEX session_by_user ON session (user_id);
GRANT SELECT, INSERT, UPDATE, DELETE ON session TO clubnesh_platform;

-- Invitation and password reset links: hashed, single use, valid 24 hours.
CREATE TABLE one_time_token (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
	purpose text NOT NULL CHECK (purpose IN ('INVITATION', 'PASSWORD_RESET')),
	token_hash bytea NOT NULL UNIQUE,
	created_at timestamptz NOT NULL,
	expires_at timestamptz NOT NULL,
	used_at timestamptz
);
CREATE INDEX one_time_token_user ON one_time_token (user_id);
GRANT SELECT, INSERT, UPDATE ON one_time_token TO clubnesh_platform;

-- Failed logins per e-mail, for the lock after 10 failures in 15 minutes.
CREATE TABLE login_attempt (
	id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
	email text NOT NULL,
	attempted_at timestamptz NOT NULL
);
CREATE INDEX login_attempt_email ON login_attempt (email, attempted_at);
GRANT SELECT, INSERT, DELETE ON login_attempt TO clubnesh_platform;
