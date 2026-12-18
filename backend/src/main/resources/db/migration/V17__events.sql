-- Events with shifts and helper signups (change add-event-staffing, design decisions 2 and 3).
--
-- Occupancy is counted (count(*) per shift), not stored. After the retention run the signup rows stay without
-- personal data, so the numbers remain correct.

CREATE TABLE event (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	title text NOT NULL CHECK (length(trim(title)) > 0),
	description text,
	location text,
	starts_at timestamptz NOT NULL,
	ends_at timestamptz NOT NULL,
	signup_deadline timestamptz,
	status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'PUBLISHED', 'CLOSED', 'CANCELLED')),
	-- Share link the admin copies again and again, therefore in clear text; resolved via public_event_link.
	public_token text NOT NULL UNIQUE,
	-- Set by the retention run once the helpers' personal data is gone.
	purged_at timestamptz,
	created_at timestamptz NOT NULL,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	CONSTRAINT event_times CHECK (ends_at > starts_at)
);
CREATE INDEX event_club_start ON event (club_id, starts_at);

ALTER TABLE event ENABLE ROW LEVEL SECURITY;
ALTER TABLE event FORCE ROW LEVEL SECURITY;
CREATE POLICY event_tenant ON event TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON event TO clubnesh_app;

CREATE TABLE event_shift (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	event_id uuid NOT NULL,
	task text NOT NULL CHECK (length(trim(task)) > 0),
	description text,
	starts_at timestamptz NOT NULL,
	ends_at timestamptz NOT NULL,
	needed int NOT NULL CHECK (needed >= 1),
	position int NOT NULL DEFAULT 0,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, event_id) REFERENCES event (club_id, id) ON DELETE CASCADE,
	CONSTRAINT event_shift_times CHECK (ends_at > starts_at)
);
CREATE INDEX event_shift_event ON event_shift (event_id, position);

ALTER TABLE event_shift ENABLE ROW LEVEL SECURITY;
ALTER TABLE event_shift FORCE ROW LEVEL SECURITY;
CREATE POLICY event_shift_tenant ON event_shift TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON event_shift TO clubnesh_app;

-- One row per submission: groups all signups of one person; the personal link reaches them. Only the SHA-256 hash
-- of the personal token is stored (it is only in the confirmation mail).
CREATE TABLE event_signup_person (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	event_id uuid NOT NULL,
	access_token_hash bytea NOT NULL UNIQUE,
	created_at timestamptz NOT NULL,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, event_id) REFERENCES event (club_id, id) ON DELETE CASCADE
);
CREATE INDEX event_signup_person_event ON event_signup_person (event_id);

ALTER TABLE event_signup_person ENABLE ROW LEVEL SECURITY;
ALTER TABLE event_signup_person FORCE ROW LEVEL SECURITY;
CREATE POLICY event_signup_person_tenant ON event_signup_person TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON event_signup_person TO clubnesh_app;

-- Personal fields may be NULL after the retention run. person_id is NULL for admin entries without e-mail and after
-- the retention run.
CREATE TABLE event_signup (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	shift_id uuid NOT NULL,
	person_id uuid,
	first_name text,
	last_name text,
	email text,
	phone text,
	comment text,
	source text NOT NULL CHECK (source IN ('PUBLIC', 'ADMIN')),
	created_at timestamptz NOT NULL,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, shift_id) REFERENCES event_shift (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, person_id) REFERENCES event_signup_person (club_id, id) ON DELETE SET NULL (person_id)
);
CREATE UNIQUE INDEX event_signup_shift_email ON event_signup (shift_id, lower(email)) WHERE email IS NOT NULL;
CREATE INDEX event_signup_person_idx ON event_signup (person_id);

ALTER TABLE event_signup ENABLE ROW LEVEL SECURITY;
ALTER TABLE event_signup FORCE ROW LEVEL SECURITY;
CREATE POLICY event_signup_tenant ON event_signup TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON event_signup TO clubnesh_app;

-- Platform table (design decision 3): maps the hash of a public token (event link or personal link) to its club, so
-- a request without login can choose the club before it reads under row-level security. Only clubnesh_platform reads
-- it. clubnesh_app has no rights on the table and writes only through the SECURITY DEFINER functions below, which
-- accept nothing but the club of the running transaction.
CREATE TABLE public_event_link (
	token_hash bytea PRIMARY KEY,
	kind text NOT NULL CHECK (kind IN ('EVENT', 'PERSON')),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	target_id uuid NOT NULL
);
CREATE INDEX public_event_link_target ON public_event_link (target_id);

ALTER TABLE public_event_link ENABLE ROW LEVEL SECURITY;
ALTER TABLE public_event_link FORCE ROW LEVEL SECURITY;
-- Required for every table with club_id (RlsCoverageTest); without a GRANT it gives clubnesh_app no access.
CREATE POLICY public_event_link_tenant ON public_event_link TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
-- The functions run as the owner, which is subject to the forced row-level security as well.
CREATE POLICY public_event_link_owner ON public_event_link TO clubnesh_owner
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
CREATE POLICY public_event_link_platform ON public_event_link FOR SELECT TO clubnesh_platform
	USING (true);
GRANT SELECT ON public_event_link TO clubnesh_platform;

-- Sets the link of a target; an EVENT link replaces the previous link of the same event (new link → old one invalid).
CREATE FUNCTION set_public_event_link(p_token_hash bytea, p_kind text, p_club_id uuid, p_target_id uuid)
	RETURNS void
	LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
	AS $$
BEGIN
	IF p_club_id IS NULL OR p_club_id IS DISTINCT FROM app_club_id() THEN
		RAISE EXCEPTION 'public_event_link: club % is not the club of the transaction', p_club_id
			USING ERRCODE = 'insufficient_privilege';
	END IF;
	IF p_kind = 'EVENT' THEN
		DELETE FROM public_event_link WHERE target_id = p_target_id AND kind = 'EVENT' AND club_id = p_club_id;
	END IF;
	INSERT INTO public_event_link (token_hash, kind, club_id, target_id)
	VALUES (p_token_hash, p_kind, p_club_id, p_target_id);
END
$$;

-- Removes the links of the given targets (events or persons) of the club of the transaction.
CREATE FUNCTION delete_public_event_link(p_target_ids uuid[])
	RETURNS int
	LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_temp
	AS $$
DECLARE
	deleted int;
BEGIN
	IF app_club_id() IS NULL THEN
		RAISE EXCEPTION 'public_event_link: no club in the transaction' USING ERRCODE = 'insufficient_privilege';
	END IF;
	DELETE FROM public_event_link WHERE target_id = ANY (p_target_ids) AND club_id = app_club_id();
	GET DIAGNOSTICS deleted = ROW_COUNT;
	RETURN deleted;
END
$$;

REVOKE ALL ON FUNCTION set_public_event_link(bytea, text, uuid, uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION delete_public_event_link(uuid[]) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION set_public_event_link(bytea, text, uuid, uuid) TO clubnesh_app;
GRANT EXECUTE ON FUNCTION delete_public_event_link(uuid[]) TO clubnesh_app;
