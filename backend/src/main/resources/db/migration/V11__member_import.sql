-- Member import: uploaded file kept between preview and confirmation, then the protocol (task 4.5), and the club's
-- assignment of remark keys to fields (task 4.6, design decision 13).

CREATE TABLE member_import (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	user_id uuid REFERENCES app_user (id) ON DELETE SET NULL,
	file_name text NOT NULL,
	profile text NOT NULL CHECK (profile IN ('CLUBDESK', 'CLUBNESH')),
	status text NOT NULL DEFAULT 'PREVIEW' CHECK (status IN ('PREVIEW', 'DONE')),
	-- Removed after the import is confirmed.
	content bytea,
	created_count int,
	updated_count int,
	unchanged_count int,
	skipped_count int,
	error_count int,
	-- Rows with errors: [{"line": 12, "errors": {...}}]
	errors jsonb,
	created_at timestamptz NOT NULL DEFAULT now(),
	confirmed_at timestamptz,
	PRIMARY KEY (id),
	CHECK (length(content) <= 10485760)
);
CREATE INDEX member_import_club ON member_import (club_id, created_at DESC);

CREATE TABLE member_import_remark_key (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	-- Key before the colon in "Schlüssel: Wert", compared without case.
	key text NOT NULL CHECK (length(trim(key)) > 0),
	target text NOT NULL CHECK (target IN ('GUARDIAN', 'CUSTOM_FIELD', 'REMARK')),
	-- Relation for guardians (e.g. "Mutter"), field name for custom fields.
	value text,
	PRIMARY KEY (club_id, key)
);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['member_import', 'member_import_remark_key']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;
