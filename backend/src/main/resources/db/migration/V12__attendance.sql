-- Link between a member and his user account (leader invited as trainer, task 5.3).
ALTER TABLE member ADD COLUMN user_id uuid REFERENCES app_user (id) ON DELETE SET NULL;
CREATE UNIQUE INDEX member_user ON member (club_id, user_id) WHERE user_id IS NOT NULL;

-- Attendance, its history, trainers and guests per training (task 6.1, spec attendance-tracking, design decision 6).

CREATE TABLE attendance (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	training_id uuid NOT NULL,
	member_id uuid NOT NULL,
	status text NOT NULL CHECK (status IN ('PRESENT', 'EXCUSED', 'ABSENT')),
	-- Time the change was made on the device; the newest wins.
	recorded_at timestamptz NOT NULL,
	recorded_by uuid REFERENCES app_user (id) ON DELETE SET NULL,
	updated_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (training_id, member_id),
	FOREIGN KEY (club_id, training_id) REFERENCES training (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);
CREATE INDEX attendance_member ON attendance (club_id, member_id);

CREATE TABLE attendance_history (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	training_id uuid NOT NULL,
	member_id uuid NOT NULL,
	old_status text,
	new_status text NOT NULL,
	recorded_at timestamptz NOT NULL,
	user_id uuid REFERENCES app_user (id) ON DELETE SET NULL,
	-- Kept when the user is deleted later.
	user_email text,
	changed_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	FOREIGN KEY (club_id, training_id) REFERENCES training (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);
CREATE INDEX attendance_history_entry ON attendance_history (training_id, member_id, changed_at DESC);

-- Who led a training.
CREATE TABLE training_trainer (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	training_id uuid NOT NULL,
	user_id uuid NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
	PRIMARY KEY (training_id, user_id),
	FOREIGN KEY (club_id, training_id) REFERENCES training (club_id, id) ON DELETE CASCADE
);

-- Guests and trial participants; not members.
CREATE TABLE training_guest (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	training_id uuid NOT NULL,
	name text NOT NULL CHECK (length(trim(name)) > 0),
	phone text,
	created_by uuid REFERENCES app_user (id) ON DELETE SET NULL,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	FOREIGN KEY (club_id, training_id) REFERENCES training (club_id, id) ON DELETE CASCADE
);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['attendance', 'attendance_history', 'training_trainer', 'training_guest']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;
-- The history is append-only for the application.
REVOKE UPDATE, DELETE ON attendance_history FROM clubnesh_app;
