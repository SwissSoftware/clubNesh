-- Import of invoices from Clubdesk (change import-clubdesk-invoices, design decisions 1 to 3).
-- Imported invoices are normal ISSUED invoices with source CLUBDESK; the amount already paid in Clubdesk becomes a
-- takeover payment (source CLUBDESK_IMPORT) allocated to the invoice.

CREATE TABLE invoice_import (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	club_id uuid NOT NULL REFERENCES club (id) ON DELETE CASCADE,
	-- CLUBDESK only for now; other systems would get their own parser.
	format text NOT NULL DEFAULT 'CLUBDESK' CHECK (format IN ('CLUBDESK')),
	file_name text NOT NULL,
	-- SHA-256 of the file, hex; for the protocol only (duplicates are detected on the invoices).
	file_hash text NOT NULL,
	account_id uuid,
	user_id uuid REFERENCES app_user (id) ON DELETE SET NULL,
	status text NOT NULL DEFAULT 'PREVIEW' CHECK (status IN ('PREVIEW', 'DONE', 'UNDONE')),
	-- The uploaded file with personal data; kept until confirmed or discarded, at most 24 hours.
	content bytea,
	row_count int,
	new_count int,
	already_count int,
	conflict_count int,
	skipped_count int,
	error_count int,
	no_member_count int,
	-- Sum of the open amounts of the new invoices.
	open_total numeric(12, 2),
	created_at timestamptz NOT NULL DEFAULT now(),
	confirmed_at timestamptz,
	undone_at timestamptz,
	undone_by uuid REFERENCES app_user (id) ON DELETE SET NULL,
	PRIMARY KEY (id),
	UNIQUE (club_id, id),
	FOREIGN KEY (club_id, account_id) REFERENCES payment_account (club_id, id) ON DELETE SET NULL (account_id),
	CHECK (length(content) <= 10485760)
);
CREATE INDEX invoice_import_club ON invoice_import (club_id, created_at DESC);
CREATE INDEX invoice_import_pending ON invoice_import (created_at) WHERE content IS NOT NULL;

ALTER TABLE invoice
	ADD COLUMN source text NOT NULL DEFAULT 'CLUBNESH' CHECK (source IN ('CLUBNESH', 'CLUBDESK')),
	ADD COLUMN import_id uuid,
	-- Clubdesk [Id] of the recipient, for display and tracing only.
	ADD COLUMN external_id text,
	ADD FOREIGN KEY (club_id, import_id) REFERENCES invoice_import (club_id, id) ON DELETE CASCADE,
	ADD CHECK (source = 'CLUBNESH' OR status <> 'DRAFT');
CREATE INDEX invoice_by_import ON invoice (import_id) WHERE import_id IS NOT NULL;

ALTER TABLE payment DROP CONSTRAINT payment_source_check;
ALTER TABLE payment
	ADD CONSTRAINT payment_source_check
		CHECK (source IN ('CAMT', 'BANK_CSV', 'RAISENOW', 'PAYPAL', 'MANUAL', 'CLUBDESK_IMPORT')),
	ADD COLUMN invoice_import_id uuid,
	ADD FOREIGN KEY (club_id, invoice_import_id) REFERENCES invoice_import (club_id, id) ON DELETE CASCADE,
	ADD CHECK ((source = 'CLUBDESK_IMPORT') = (invoice_import_id IS NOT NULL));
CREATE INDEX payment_by_invoice_import ON payment (invoice_import_id) WHERE invoice_import_id IS NOT NULL;

ALTER TABLE invoice_import ENABLE ROW LEVEL SECURITY;
ALTER TABLE invoice_import FORCE ROW LEVEL SECURITY;
CREATE POLICY invoice_import_tenant ON invoice_import TO clubnesh_app USING (club_id = app_club_id())
	WITH CHECK (club_id = app_club_id());
GRANT SELECT, INSERT, UPDATE, DELETE ON invoice_import TO clubnesh_app;
