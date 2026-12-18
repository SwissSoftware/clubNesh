-- Mail quota (change mail-quota-aware-queue): priority 0 for account mails (invitation, password reset, data export
-- link) that go before invoices and reminders and may use the reserved part of the daily quota; 1 for all others.

ALTER TABLE mail_outbox ADD COLUMN priority smallint NOT NULL DEFAULT 1;
UPDATE mail_outbox SET priority = 0 WHERE kind IN ('INVITATION', 'PASSWORD_RESET', 'DATA_EXPORT');

DROP INDEX mail_outbox_pending;
CREATE INDEX mail_outbox_pending ON mail_outbox (priority, created_at) WHERE status = 'PENDING';
-- Counting the mails sent in the current day and month against the quota.
CREATE INDEX mail_outbox_sent ON mail_outbox (sent_at) WHERE status = 'SENT';
