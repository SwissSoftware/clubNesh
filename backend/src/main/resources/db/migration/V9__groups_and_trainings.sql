-- Groups, functions, trainers, memberships, training series and trainings, closures (task 5.1, spec training-groups,
-- design decision 5). Foreign keys between club tables include club_id, so no row can point into another club.

CREATE TABLE training_group (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	name text NOT NULL CHECK (length(trim(name)) > 0),
	-- TRAINING has a schedule and attendance; ORGANIZATION (board, passive members, sponsors) has neither.
	type text NOT NULL DEFAULT 'TRAINING' CHECK (type IN ('TRAINING', 'ORGANIZATION')),
	description text,
	season text,
	location text,
	archived_at timestamptz,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, name)
);

-- Functions are defined per club and used in any group, e.g. "Präsident(in)" or a leader function.
CREATE TABLE group_function (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	name text NOT NULL CHECK (length(trim(name)) > 0),
	-- Leaders are not participants in attendance lists and can be invited as trainers.
	is_leader boolean NOT NULL DEFAULT false,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, name)
);

CREATE TABLE group_trainer (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	group_id uuid NOT NULL,
	user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
	PRIMARY KEY (group_id, user_id),
	FOREIGN KEY (club_id, group_id) REFERENCES training_group (club_id, id) ON DELETE CASCADE
);
CREATE INDEX group_trainer_user ON group_trainer (club_id, user_id);

-- Membership of a member in a group from valid_from to valid_to (inclusive; NULL = open), with at most one function.
CREATE TABLE group_membership (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	group_id uuid NOT NULL,
	member_id uuid NOT NULL,
	function_id uuid,
	valid_from date NOT NULL,
	valid_to date,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, group_id) REFERENCES training_group (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, function_id) REFERENCES group_function (club_id, id) ON DELETE RESTRICT,
	CHECK (valid_to IS NULL OR valid_to >= valid_from)
);
CREATE INDEX group_membership_group ON group_membership (club_id, group_id, valid_from);
CREATE INDEX group_membership_member ON group_membership (club_id, member_id);

CREATE TABLE training_series (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	group_id uuid NOT NULL,
	-- ISO weekday: 1 = Monday ... 7 = Sunday.
	weekday smallint NOT NULL CHECK (weekday BETWEEN 1 AND 7),
	start_time time NOT NULL,
	end_time time NOT NULL,
	location text,
	valid_from date NOT NULL,
	valid_to date NOT NULL,
	-- Trainings exist up to this date (at most 12 months ahead, extended nightly).
	generated_until date,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, group_id) REFERENCES training_group (club_id, id) ON DELETE CASCADE,
	CHECK (end_time > start_time),
	CHECK (valid_to >= valid_from)
);

-- Periods without training for the whole club (holidays, hall closures).
CREATE TABLE club_closure (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	label text NOT NULL CHECK (length(trim(label)) > 0),
	from_date date NOT NULL,
	to_date date NOT NULL,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	CHECK (to_date >= from_date)
);

CREATE TABLE training (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	group_id uuid NOT NULL,
	series_id uuid,
	-- The series date this training was generated for; stays when the training is moved.
	series_date date,
	date date NOT NULL,
	start_time time NOT NULL,
	end_time time NOT NULL,
	location text,
	cancelled boolean NOT NULL DEFAULT false,
	cancel_reason text,
	closure_id uuid,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (series_id, series_date),
	FOREIGN KEY (club_id, group_id) REFERENCES training_group (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, series_id) REFERENCES training_series (club_id, id) ON DELETE SET NULL (series_id),
	FOREIGN KEY (club_id, closure_id) REFERENCES club_closure (club_id, id) ON DELETE SET NULL (closure_id),
	CHECK (end_time > start_time)
);
CREATE INDEX training_group_date ON training (club_id, group_id, date);
CREATE INDEX training_date ON training (club_id, date);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['training_group', 'group_function', 'group_trainer', 'group_membership',
			'training_series', 'club_closure', 'training']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;
