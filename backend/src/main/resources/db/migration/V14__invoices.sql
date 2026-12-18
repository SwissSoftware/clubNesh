-- Invoice runs, invoices, lines and the payment status (task 8.1, spec membership-billing, design decision 7).
-- An invoice is DRAFT, ISSUED or CANCELLED; whether it is paid follows from the payments allocated to it
-- (view invoice_payment_state, completed with the payments in task 9.1).

CREATE TABLE invoice_run (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	title text NOT NULL CHECK (length(trim(title)) > 0),
	reference_date date NOT NULL,
	invoice_date date NOT NULL,
	due_date date NOT NULL,
	group_ids uuid[] NOT NULL,
	-- DRAFT: drafts can be changed; ISSUING: "Freigeben und versenden" is running; ISSUED: done.
	status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ISSUING', 'ISSUED')),
	issue_total int NOT NULL DEFAULT 0,
	issue_done int NOT NULL DEFAULT 0,
	issue_error text,
	created_by uuid REFERENCES app_user (id) ON DELETE SET NULL,
	created_at timestamptz NOT NULL DEFAULT now(),
	issued_at timestamptz,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	CHECK (due_date >= invoice_date)
);

CREATE TABLE invoice (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	run_id uuid,
	status text NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'ISSUED', 'CANCELLED')),
	-- Set on issue, gapless per club; kept when cancelled.
	number bigint,
	reference text,
	title text NOT NULL CHECK (length(trim(title)) > 0),
	invoice_date date NOT NULL,
	due_date date NOT NULL,
	-- Recipient: MEMBER (incl. companies) or HOUSEHOLD; the address lines are a snapshot.
	recipient_kind text NOT NULL CHECK (recipient_kind IN ('MEMBER', 'HOUSEHOLD')),
	recipient_member_id uuid,
	household_id uuid,
	recipient_salutation text,
	recipient_name text NOT NULL,
	-- E.g. "An die Eltern von Mia Muster" above the address.
	recipient_attention text,
	recipient_street text,
	recipient_address_extra text,
	recipient_postal_code text,
	recipient_city text,
	recipient_country text,
	recipient_email text,
	shipping text NOT NULL DEFAULT 'EMAIL' CHECK (shipping IN ('EMAIL', 'POST')),
	-- Club and account snapshot, frozen on issue.
	club_name text,
	club_street text,
	club_postal_code text,
	club_city text,
	club_contact_email text,
	intro_text text,
	closing_text text,
	account_id uuid,
	account_iban text,
	account_holder_name text,
	account_holder_street text,
	account_holder_postal_code text,
	account_holder_city text,
	account_holder_country text,
	total numeric(10, 2) NOT NULL DEFAULT 0,
	-- NONE (draft), EMAIL_QUEUED, EMAIL_SENT, EMAIL_FAILED, PRINT (in the collective PDF).
	delivery_status text NOT NULL DEFAULT 'NONE'
		CHECK (delivery_status IN ('NONE', 'EMAIL_QUEUED', 'EMAIL_SENT', 'EMAIL_FAILED', 'PRINT')),
	delivery_error text,
	-- 0 = none, 1 = payment reminder, 2 = dunning letter (task 9.9).
	reminder_level smallint NOT NULL DEFAULT 0 CHECK (reminder_level BETWEEN 0 AND 2),
	last_reminder_date date,
	issued_at timestamptz,
	cancelled_at timestamptz,
	cancel_reason text,
	created_by uuid REFERENCES app_user (id) ON DELETE SET NULL,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, run_id) REFERENCES invoice_run (club_id, id) ON DELETE CASCADE,
	-- Members keep their invoices; deleting a member anonymizes instead (task 4.8).
	FOREIGN KEY (club_id, recipient_member_id) REFERENCES member (club_id, id) ON DELETE SET NULL (recipient_member_id),
	FOREIGN KEY (club_id, household_id) REFERENCES household (club_id, id) ON DELETE SET NULL (household_id),
	FOREIGN KEY (club_id, account_id) REFERENCES payment_account (club_id, id) ON DELETE SET NULL (account_id),
	CHECK (status = 'DRAFT' OR (number IS NOT NULL AND reference IS NOT NULL AND account_iban IS NOT NULL)),
	CHECK (status <> 'CANCELLED' OR cancel_reason IS NOT NULL),
	CHECK (due_date >= invoice_date)
);
CREATE UNIQUE INDEX invoice_number ON invoice (club_id, number) WHERE number IS NOT NULL;
CREATE UNIQUE INDEX invoice_reference ON invoice (club_id, reference) WHERE reference IS NOT NULL;
CREATE INDEX invoice_by_run ON invoice (club_id, run_id);
CREATE INDEX invoice_by_title ON invoice (club_id, title);

-- The members an invoice covers (all members of a package), so a run does not bill them twice for the same title.
CREATE TABLE invoice_member (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	invoice_id uuid NOT NULL,
	member_id uuid NOT NULL,
	PRIMARY KEY (invoice_id, member_id),
	FOREIGN KEY (club_id, invoice_id) REFERENCES invoice (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, member_id) REFERENCES member (club_id, id) ON DELETE CASCADE
);
CREATE INDEX invoice_member_member ON invoice_member (club_id, member_id);

CREATE TABLE invoice_line (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	invoice_id uuid NOT NULL,
	position int NOT NULL CHECK (position >= 1),
	description text NOT NULL CHECK (length(trim(description)) > 0),
	quantity numeric(10, 2) NOT NULL DEFAULT 1,
	unit_price numeric(10, 2) NOT NULL,
	amount numeric(10, 2) NOT NULL,
	-- GROUP_FEE, FUNCTION_FEE, PACKAGE, LEADER_DISCOUNT or MANUAL.
	kind text NOT NULL DEFAULT 'MANUAL',
	PRIMARY KEY (id),
	UNIQUE (invoice_id, position),
	FOREIGN KEY (club_id, invoice_id) REFERENCES invoice (club_id, id) ON DELETE CASCADE
);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['invoice_run', 'invoice', 'invoice_member', 'invoice_line']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;

-- Payment status per invoice. security_invoker, so row-level security of the caller applies. Without payments yet;
-- replaced in V15 when payments and allocations exist.
CREATE VIEW invoice_payment_state WITH (security_invoker = true) AS
SELECT i.id AS invoice_id, i.club_id, i.total, 0::numeric(10, 2) AS paid, i.total AS open_amount,
	NULL::date AS last_payment_date
FROM invoice i;
GRANT SELECT ON invoice_payment_state TO clubnesh_app;
