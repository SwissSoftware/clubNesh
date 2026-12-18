-- Log of sensitive actions per club (task 2.8, design decision 10): login, role changes, data export, member
-- deletion, invoice runs, cancellations, payment imports.

CREATE TABLE audit_event (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	user_id uuid,
	-- Snapshot, so the log stays readable after the account is gone.
	user_email text,
	action text NOT NULL,
	target text,
	details jsonb NOT NULL DEFAULT '{}',
	created_at timestamptz NOT NULL
);
CREATE INDEX audit_event_club_time ON audit_event (club_id, created_at DESC);

ALTER TABLE audit_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_event FORCE ROW LEVEL SECURITY;
CREATE POLICY audit_event_tenant ON audit_event TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
-- Platform actions (club created, login) write entries but never read them.
CREATE POLICY audit_event_platform ON audit_event FOR INSERT TO clubnesh_platform
	WITH CHECK (true);
GRANT SELECT, INSERT ON audit_event TO clubnesh_app;
GRANT INSERT ON audit_event TO clubnesh_platform;
