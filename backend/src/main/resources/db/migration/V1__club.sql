-- Clubs (tenants) and their counters (task 2.1, design decision 2).
--
-- Every club-related table has club_id and row-level security that only shows rows of the club in the
-- transaction-local setting app.club_id (see docs/migrations.md for the template). Without a club, app_club_id()
-- is NULL and queries return no rows.

CREATE FUNCTION app_club_id() RETURNS uuid
	LANGUAGE sql STABLE
	-- After SET LOCAL ends the setting is '' (not NULL) on that connection; treat both as "no club".
	AS $$ SELECT NULLIF(current_setting('app.club_id', true), '')::uuid $$;

CREATE TABLE club (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	code text NOT NULL UNIQUE CHECK (code ~ '^[a-z0-9][a-z0-9-]{1,39}$'),
	name text NOT NULL CHECK (length(trim(name)) > 0),
	created_at timestamptz NOT NULL DEFAULT now()
);

-- The club row itself: the runtime role sees and changes only its own club; the platform role sees all clubs.
ALTER TABLE club ENABLE ROW LEVEL SECURITY;
ALTER TABLE club FORCE ROW LEVEL SECURITY;
CREATE POLICY club_tenant ON club TO clubnesh_app
	USING (id = app_club_id()) WITH CHECK (id = app_club_id());
CREATE POLICY club_platform ON club TO clubnesh_platform
	USING (true) WITH CHECK (true);
GRANT SELECT, UPDATE ON club TO clubnesh_app;
GRANT SELECT, INSERT, UPDATE ON club TO clubnesh_platform;

-- Gapless counters per club, e.g. 'invoice' and 'member' (design decision 7). Taken with SELECT ... FOR UPDATE.
CREATE TABLE club_counter (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	name text NOT NULL,
	next_value bigint NOT NULL CHECK (next_value > 0),
	PRIMARY KEY (club_id, name)
);

ALTER TABLE club_counter ENABLE ROW LEVEL SECURITY;
ALTER TABLE club_counter FORCE ROW LEVEL SECURITY;
CREATE POLICY club_counter_tenant ON club_counter TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE ON club_counter TO clubnesh_app;
