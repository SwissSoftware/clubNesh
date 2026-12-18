package ch.clubnesh.billing;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.billing.Invoices.Run;
import ch.clubnesh.club.PaymentAccountService.Account;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.BackgroundJobs;
import ch.clubnesh.common.TenantContext;

/**
 * "Freigeben und versenden" for a whole run as a background job (spec membership-billing, design decision 7): all
 * drafts get their numbers in one transaction, then the mails go into the outbox in batches while the run shows the
 * progress.
 */
@Service
public class InvoiceRunIssuer {

	static final int MAIL_BATCH = 25;

	private static final Logger log = LoggerFactory.getLogger(InvoiceRunIssuer.class);

	private final JdbcClient jdbc;
	private final TransactionTemplate tx;
	private final InvoiceService invoices;
	private final BackgroundJobs jobs;
	private final Clock clock;

	InvoiceRunIssuer(JdbcClient jdbc, TransactionTemplate tx, InvoiceService invoices, BackgroundJobs jobs,
			Clock clock) {
		this.jdbc = jdbc;
		this.tx = tx;
		this.invoices = invoices;
		this.jobs = jobs;
		this.clock = clock;
	}

	/** Checks the run and starts the job; the returned run shows {@code ISSUING} (or already {@code ISSUED}). */
	public Run start(UUID runId) {
		UUID club = TenantContext.require();
		tx.executeWithoutResult(s -> {
			Run run = invoices.run(runId);
			if (!"DRAFT".equals(run.status())) {
				throw ApiException.conflict("error.invoice.runNotDraft");
			}
			if (run.drafts() == 0) {
				throw ApiException.conflict("error.invoice.runEmpty");
			}
			invoices.requireDefaultAccount();
			jdbc.sql("""
					UPDATE invoice_run SET status = 'ISSUING', issue_total = ?, issue_done = 0, issue_error = NULL
					WHERE id = ?""").params(run.drafts(), runId).update();
		});
		jobs.submit(club, () -> issue(runId));
		return tx.execute(s -> invoices.run(runId));
	}

	/** The job; also used directly by tests to issue runs in parallel. */
	void issue(UUID runId) {
		List<UUID> ids;
		try {
			ids = tx.execute(s -> {
				Account account = invoices.requireDefaultAccount();
				List<UUID> drafts = jdbc.sql("""
						SELECT id FROM invoice WHERE run_id = ? AND status = 'DRAFT'
						ORDER BY lower(recipient_name), id""").param(runId).query(UUID.class).list();
				for (UUID id : drafts) {
					invoices.issue(id, account);
				}
				return drafts;
			});
		}
		catch (RuntimeException e) {
			log.warn("Issuing run {} failed", runId, e);
			tx.executeWithoutResult(s -> jdbc.sql("UPDATE invoice_run SET status = 'DRAFT', issue_error = ? WHERE id = ?")
				.params(String.valueOf(e.getMessage()), runId).update());
			return;
		}
		try {
			for (int from = 0; from < ids.size(); from += MAIL_BATCH) {
				List<UUID> batch = ids.subList(from, Math.min(ids.size(), from + MAIL_BATCH));
				tx.executeWithoutResult(s -> {
					batch.forEach(invoices::deliver);
					jdbc.sql("UPDATE invoice_run SET issue_done = issue_done + ? WHERE id = ?").params(batch.size(), runId)
						.update();
				});
			}
			tx.executeWithoutResult(s -> jdbc.sql("UPDATE invoice_run SET status = 'ISSUED', issued_at = ? WHERE id = ?")
				.params(OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC), runId).update());
		}
		catch (RuntimeException e) {
			// The invoices are issued; only queuing mails failed. The run stays ISSUING with the error to retry.
			log.warn("Queuing mails of run {} failed", runId, e);
			tx.executeWithoutResult(s -> jdbc.sql("UPDATE invoice_run SET issue_error = ? WHERE id = ?")
				.params(String.valueOf(e.getMessage()), runId).update());
		}
	}

}
