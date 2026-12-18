-- Households (task 4.4, design decision 12): stored so invoices stay stable and manual decisions survive.

CREATE TABLE household (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	-- Normalized street and postal code the household was formed at.
	address_key text NOT NULL,
	-- Invoice recipient chosen by the admin; NULL = oldest adult with e-mail.
	recipient_member_id uuid,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, recipient_member_id) REFERENCES member (club_id, id) ON DELETE SET NULL (recipient_member_id)
);

-- A member belongs to at most one household.
CREATE TABLE household_member (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	household_id uuid NOT NULL,
	member_id uuid NOT NULL,
	-- Added by the admin (or confirmed suggestion) rather than by the automatic detection.
	manual boolean NOT NULL DEFAULT false,
	PRIMARY KEY (member_id),
	FOREIGN KEY (club_id, household_id) REFERENCES household (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);
CREATE INDEX household_member_household ON household_member (household_id);

-- Same address, different last name: shown for confirmation, never merged automatically.
CREATE TABLE household_suggestion (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_a uuid NOT NULL,
	member_b uuid NOT NULL,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, member_a, member_b),
	FOREIGN KEY (club_id, member_a) REFERENCES member (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_b) REFERENCES member (club_id, id) ON DELETE CASCADE,
	CHECK (member_a < member_b)
);

-- Manual separations; the detection never puts these two members together again.
CREATE TABLE household_exclusion (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_a uuid NOT NULL,
	member_b uuid NOT NULL,
	PRIMARY KEY (club_id, member_a, member_b),
	FOREIGN KEY (club_id, member_a) REFERENCES member (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_b) REFERENCES member (club_id, id) ON DELETE CASCADE,
	CHECK (member_a < member_b)
);

-- Hints for the household overview, e.g. a member who moved out.
CREATE TABLE household_notice (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_id uuid NOT NULL,
	kind text NOT NULL CHECK (kind IN ('MOVED_OUT')),
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['household', 'household_member', 'household_suggestion', 'household_exclusion',
			'household_notice']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;
