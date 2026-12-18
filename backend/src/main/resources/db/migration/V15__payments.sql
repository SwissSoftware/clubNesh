-- Payments, import logs, allocations, bank CSV profiles and reminders (task 9.1, design decision 9).

-- Name similarity for suggestions (trusted extension, the database owner may create it).
CREATE EXTENSION IF NOT EXISTS pg_trgm;

-- Swiss phone numbers in E.164 ("079 100 10 01", "0041 79…", "+41 79…" -> "+41791001001"); NULL if not a number.
CREATE FUNCTION phone_e164(phone text) RETURNS text
	LANGUAGE sql IMMUTABLE
	AS $$
	SELECT CASE
		WHEN d IS NULL OR length(d) < 9 THEN NULL
		WHEN p LIKE '+%' THEN '+' || d
		WHEN d LIKE '00%' THEN '+' || substr(d, 3)
		WHEN d LIKE '0%' THEN '+41' || substr(d, 2)
		ELSE '+' || d
	END
	FROM (SELECT trim(phone) AS p, nullif(regexp_replace(phone, '[^0-9]', '', 'g'), '') AS d) x
	$$;

CREATE TABLE payment_import (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	format text NOT NULL CHECK (format IN ('CAMT', 'BANK_CSV', 'RAISENOW', 'PAYPAL')),
	file_name text NOT NULL,
	account_id uuid,
	user_id uuid,
	user_email text,
	new_count integer NOT NULL DEFAULT 0,
	duplicate_count integer NOT NULL DEFAULT 0,
	assigned_count integer NOT NULL DEFAULT 0,
	review_count integer NOT NULL DEFAULT 0,
	payout_count integer NOT NULL DEFAULT 0,
	created_at timestamptz NOT NULL DEFAULT now(),
	undone_at timestamptz,
	undone_by uuid,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, account_id) REFERENCES payment_account (club_id, id) ON DELETE SET NULL (account_id)
);

CREATE TABLE payment (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	import_id uuid,
	account_id uuid,
	-- MANUAL: entered by the treasurer (cash or bank).
	source text NOT NULL CHECK (source IN ('CAMT', 'BANK_CSV', 'RAISENOW', 'PAYPAL', 'MANUAL')),
	-- e.g. twint, paypal, cash, bank
	method text,
	-- COLLECTIVE_PAYOUT: a payout of RaiseNow on the bank statement; never allocated, never counted twice.
	kind text NOT NULL DEFAULT 'PAYMENT' CHECK (kind IN ('PAYMENT', 'COLLECTIVE_PAYOUT')),
	booking_date date NOT NULL,
	amount numeric(10, 2) NOT NULL CHECK (amount > 0),
	fee numeric(10, 2) CHECK (fee >= 0),
	reference text,
	payer_name text,
	payer_address text,
	phone text,
	email text,
	message text,
	external_id text,
	-- External ID or hash of account, date, amount, reference and payer (duplicate check).
	dedup_key text NOT NULL,
	settled_reason text,
	settled_at timestamptz,
	settled_by uuid,
	created_by uuid,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, dedup_key),
	FOREIGN KEY (club_id, import_id) REFERENCES payment_import (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, account_id) REFERENCES payment_account (club_id, id) ON DELETE SET NULL (account_id)
);

CREATE INDEX payment_by_import ON payment (import_id);
CREATE INDEX payment_by_reference ON payment (club_id, reference);

CREATE TABLE payment_allocation (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	payment_id uuid NOT NULL,
	invoice_id uuid NOT NULL,
	amount numeric(10, 2) NOT NULL CHECK (amount > 0),
	automatic boolean NOT NULL DEFAULT false,
	created_by uuid,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (payment_id, invoice_id),
	FOREIGN KEY (club_id, payment_id) REFERENCES payment (club_id, id) ON DELETE CASCADE,
	FOREIGN KEY (club_id, invoice_id) REFERENCES invoice (club_id, id) ON DELETE CASCADE
);

CREATE INDEX payment_allocation_by_invoice ON payment_allocation (invoice_id);

-- Column mapping of the e-banking CSV per account (task 9.3).
CREATE TABLE csv_import_profile (
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	account_id uuid NOT NULL,
	mapping jsonb NOT NULL,
	updated_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (club_id, account_id),
	FOREIGN KEY (club_id, account_id) REFERENCES payment_account (club_id, id) ON DELETE CASCADE
);

-- Payment reminders (level 1) and dunning letters (level 2) (task 9.9).
CREATE TABLE reminder (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	invoice_id uuid NOT NULL,
	-- All reminders sent together; the print PDF is per batch.
	batch_id uuid NOT NULL,
	level smallint NOT NULL CHECK (level IN (1, 2)),
	reminder_date date NOT NULL,
	open_amount numeric(10, 2) NOT NULL CHECK (open_amount > 0),
	email text,
	delivery_status text NOT NULL CHECK (delivery_status IN ('EMAIL_QUEUED', 'EMAIL_SENT', 'EMAIL_FAILED', 'PRINT')),
	delivery_error text,
	created_by uuid,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, invoice_id) REFERENCES invoice (club_id, id) ON DELETE CASCADE
);

CREATE INDEX reminder_by_batch ON reminder (batch_id);

DO $$
DECLARE
	t text;
BEGIN
	FOREACH t IN ARRAY ARRAY['payment_import', 'payment', 'payment_allocation', 'csv_import_profile', 'reminder']
	LOOP
		EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
		EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
		EXECUTE format('CREATE POLICY %I ON %I TO clubnesh_app USING (club_id = app_club_id()) '
				|| 'WITH CHECK (club_id = app_club_id())', t || '_tenant', t);
		EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO clubnesh_app', t);
	END LOOP;
END
$$;

-- Paid and open amount follow from the allocations (design decision 9: undo needs no recalculation).
CREATE OR REPLACE VIEW invoice_payment_state WITH (security_invoker = true) AS
SELECT i.id AS invoice_id, i.club_id, i.total,
	coalesce(a.paid, 0)::numeric(10, 2) AS paid,
	(i.total - coalesce(a.paid, 0))::numeric(10, 2) AS open_amount,
	a.last_payment_date
FROM invoice i
LEFT JOIN (
	SELECT pa.invoice_id, sum(pa.amount) AS paid, max(p.booking_date) AS last_payment_date
	FROM payment_allocation pa
	JOIN payment p ON p.id = pa.payment_id
	GROUP BY pa.invoice_id
) a ON a.invoice_id = i.id;
