-- Data export per club (task 2.9, design decision 10): a background job writes a ZIP, downloadable for 24 hours.

CREATE TABLE data_export (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	requested_by uuid,
	status text NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED')),
	file_name text,
	-- SHA-256 of the download token; the link works without login, for 24 hours.
	token_hash bytea UNIQUE,
	created_at timestamptz NOT NULL,
	finished_at timestamptz,
	expires_at timestamptz
);

ALTER TABLE data_export ENABLE ROW LEVEL SECURITY;
ALTER TABLE data_export FORCE ROW LEVEL SECURITY;
CREATE POLICY data_export_tenant ON data_export TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
-- The download link is opened without club context; the platform role finds the file by the token hash.
CREATE POLICY data_export_platform ON data_export FOR SELECT TO clubnesh_platform USING (true);
GRANT SELECT, INSERT, UPDATE ON data_export TO clubnesh_app;
GRANT SELECT ON data_export TO clubnesh_platform;
