-- Members with all fields of the Clubdesk export, guardians and custom fields (task 4.1, spec member-management).

CREATE TABLE member (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	-- Consecutive number within the club.
	number bigint NOT NULL,
	-- ID in the source system, e.g. Clubdesk's [Id]; repeated imports update by it.
	external_id text,
	salutation text,
	title text,
	first_name text,
	last_name text,
	company text,
	street text,
	address_extra text,
	postal_code text,
	city text,
	country text,
	nationality text,
	phone_private text,
	phone_mobile text,
	phone_business text,
	fax text,
	email text,
	email_alt text,
	gender text CHECK (gender IN ('FEMALE', 'MALE', 'OTHER')),
	birth_date date,
	civil_status text,
	entry_date date,
	exit_date date,
	status text NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'PASSIVE', 'LEFT')),
	remarks text,
	website text,
	never_remind boolean NOT NULL DEFAULT false,
	shipping text NOT NULL DEFAULT 'EMAIL' CHECK (shipping IN ('EMAIL', 'POST')),
	iban text,
	bic text,
	account_holder text,
	-- Set when a member with invoices is deleted: personal data removed, amounts kept (task 4.8).
	anonymized_at timestamptz,
	created_at timestamptz NOT NULL DEFAULT now(),
	updated_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, number),
	UNIQUE (club_id, external_id),
	CONSTRAINT member_name_or_company CHECK (anonymized_at IS NOT NULL
		OR coalesce(trim(last_name), '') <> '' OR coalesce(trim(company), '') <> ''),
	CONSTRAINT member_left_has_exit CHECK (status <> 'LEFT' OR exit_date IS NOT NULL)
);
CREATE INDEX member_search ON member USING gin (
	lower(coalesce(first_name, '') || ' ' || coalesce(last_name, '') || ' ' || coalesce(company, '')) gin_trgm_ops);

ALTER TABLE member ENABLE ROW LEVEL SECURITY;
ALTER TABLE member FORCE ROW LEVEL SECURITY;
CREATE POLICY member_tenant ON member TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON member TO clubnesh_app;

-- One or two guardians per member. A guardian who is a member himself is linked instead of stored twice.
CREATE TABLE guardian (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_id uuid NOT NULL,
	position smallint NOT NULL CHECK (position IN (1, 2)),
	-- e.g. "Mutter", "Vater", "Grossmutter".
	relation text,
	linked_member_id uuid,
	name text,
	email text,
	phone text,
	street text,
	postal_code text,
	city text,
	PRIMARY KEY (id),
	UNIQUE (club_id, member_id, position),
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, linked_member_id) REFERENCES member (club_id, id) ON DELETE SET NULL (linked_member_id),
	CONSTRAINT guardian_named CHECK (linked_member_id IS NOT NULL OR coalesce(trim(name), '') <> ''),
	CONSTRAINT guardian_not_self CHECK (linked_member_id IS DISTINCT FROM member_id)
);

ALTER TABLE guardian ENABLE ROW LEVEL SECURITY;
ALTER TABLE guardian FORCE ROW LEVEL SECURITY;
CREATE POLICY guardian_tenant ON guardian TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON guardian TO clubnesh_app;

-- Club-defined fields, e.g. "Schuhgrösse" (number).
CREATE TABLE custom_field (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	name text NOT NULL CHECK (length(trim(name)) > 0),
	type text NOT NULL CHECK (type IN ('TEXT', 'NUMBER', 'DATE', 'CHOICE')),
	options text[] NOT NULL DEFAULT '{}',
	position int NOT NULL DEFAULT 0,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, name)
);

ALTER TABLE custom_field ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_field FORCE ROW LEVEL SECURITY;
CREATE POLICY custom_field_tenant ON custom_field TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field TO clubnesh_app;

CREATE TABLE custom_field_value (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	member_id uuid NOT NULL,
	field_id uuid NOT NULL,
	-- Text form: numbers with '.', dates ISO (yyyy-mm-dd).
	value text NOT NULL,
	PRIMARY KEY (member_id, field_id),
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, field_id) REFERENCES custom_field (club_id, id) ON DELETE CASCADE
);

ALTER TABLE custom_field_value ENABLE ROW LEVEL SECURITY;
ALTER TABLE custom_field_value FORCE ROW LEVEL SECURITY;
CREATE POLICY custom_field_value_tenant ON custom_field_value TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON custom_field_value TO clubnesh_app;
