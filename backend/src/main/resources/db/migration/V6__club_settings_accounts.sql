-- Club settings, payment accounts and the invoice number range (tasks 2.5 to 2.7).

ALTER TABLE club
	ADD COLUMN street text,
	ADD COLUMN postal_code text,
	ADD COLUMN city text,
	ADD COLUMN contact_email text,
	ADD COLUMN invoice_intro text,
	ADD COLUMN invoice_closing text,
	-- PNG or JPG, at most 2 MB; shown on invoice PDFs.
	ADD COLUMN logo bytea,
	ADD COLUMN logo_content_type text CHECK (logo_content_type IN ('image/png', 'image/jpeg')),
	ADD CONSTRAINT club_logo_size CHECK (logo IS NULL OR octet_length(logo) <= 2 * 1024 * 1024);

-- Highest number ever taken from a counter: a new start value must lie above it (spec club-tenancy).
ALTER TABLE club_counter ADD COLUMN highest_issued bigint;

CREATE TABLE payment_account (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	label text NOT NULL CHECK (length(trim(label)) > 0),
	-- Electronic format without blanks, e.g. CH4431999123000889012.
	iban text NOT NULL CHECK (iban ~ '^(CH|LI)[0-9]{2}[0-9A-Z]{17}$'),
	holder_name text NOT NULL,
	holder_street text,
	holder_postal_code text NOT NULL,
	holder_city text NOT NULL,
	holder_country text NOT NULL DEFAULT 'CH' CHECK (holder_country ~ '^[A-Z]{2}$'),
	-- Customer ID of the bank at the start of QR references (only for QR-IBANs).
	reference_prefix text CHECK (reference_prefix ~ '^[0-9]{1,16}$'),
	is_default boolean NOT NULL DEFAULT false,
	created_at timestamptz NOT NULL DEFAULT now(),
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	UNIQUE (club_id, iban)
);
-- At most one default account per club; the service keeps it at exactly one.
CREATE UNIQUE INDEX payment_account_default ON payment_account (club_id) WHERE is_default;

ALTER TABLE payment_account ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_account FORCE ROW LEVEL SECURITY;
CREATE POLICY payment_account_tenant ON payment_account TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON payment_account TO clubnesh_app;
