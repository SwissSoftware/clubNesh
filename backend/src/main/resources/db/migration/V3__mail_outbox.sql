-- Outgoing e-mails (task 3.3, design decision 8): written in the same transaction as the action, sent by a scheduler
-- with rate limit and up to 3 attempts. club_id is NULL for platform mails (password reset).

CREATE TABLE mail_outbox (
	id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
	club_id uuid REFERENCES club (id) ON DELETE CASCADE,
	-- What the mail belongs to, so the send status can be written back (e.g. 'INVOICE' and the invoice id).
	kind text NOT NULL,
	ref_id uuid,
	recipient text NOT NULL,
	reply_to text,
	subject text NOT NULL,
	body text NOT NULL,
	status text NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'SENT', 'FAILED')),
	attempts int NOT NULL DEFAULT 0,
	last_error text,
	next_attempt_at timestamptz NOT NULL,
	created_at timestamptz NOT NULL,
	sent_at timestamptz
);
CREATE INDEX mail_outbox_pending ON mail_outbox (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX mail_outbox_ref ON mail_outbox (ref_id);

ALTER TABLE mail_outbox ENABLE ROW LEVEL SECURITY;
ALTER TABLE mail_outbox FORCE ROW LEVEL SECURITY;
CREATE POLICY mail_outbox_tenant ON mail_outbox TO clubnesh_app
	USING (club_id = app_club_id()) WITH CHECK (club_id = app_club_id());
-- The sender works through the mails of all clubs; platform actions write mails without club.
CREATE POLICY mail_outbox_platform ON mail_outbox TO clubnesh_platform
	USING (true) WITH CHECK (true);
GRANT SELECT, INSERT ON mail_outbox TO clubnesh_app;
GRANT SELECT, INSERT, UPDATE ON mail_outbox TO clubnesh_platform;
