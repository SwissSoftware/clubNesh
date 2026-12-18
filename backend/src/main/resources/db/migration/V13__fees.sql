-- Fee rules (task 7.1, spec membership-fees, design decision 11): annual fee per group, fee per function, family
-- packages and the club's fee settings (age limits, discount per leader in a package).

-- Optional annual fee in CHF; NULL = no fee.
ALTER TABLE training_group ADD COLUMN annual_fee numeric(10, 2) CHECK (annual_fee IS NULL OR annual_fee >= 0);

-- Optional fee for a function (e.g. leaders CHF 100); replaces the group fees where the member has the function.
ALTER TABLE group_function ADD COLUMN fee numeric(10, 2) CHECK (fee IS NULL OR fee >= 0);

CREATE TABLE family_package (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	name text NOT NULL CHECK (length(trim(name)) > 0),
	amount numeric(10, 2) NOT NULL CHECK (amount >= 0),
	-- Number of adults the package covers; every package covers all children of the household.
	adults smallint NOT NULL CHECK (adults >= 1),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, name),
	UNIQUE (club_id, adults)
);

-- One row per club; missing row = defaults.
CREATE TABLE fee_settings (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	-- Children: age at the reference date at most this.
	child_max_age smallint NOT NULL DEFAULT 16 CHECK (child_max_age >= 0),
	-- Adults: age at the reference date at least this.
	adult_min_age smallint NOT NULL DEFAULT 18 CHECK (adult_min_age >= 0),
	-- Discount per leader covered by a family package.
	leader_discount numeric(10, 2) NOT NULL DEFAULT 0 CHECK (leader_discount >= 0),
	PRIMARY KEY (club_id),
	CHECK (adult_min_age > child_max_age)
);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['family_package', 'fee_settings']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;
