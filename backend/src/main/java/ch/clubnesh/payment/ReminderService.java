package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.billing.InvoicePdf;
import ch.clubnesh.billing.InvoiceService;
import ch.clubnesh.billing.Invoices.Invoice;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.mail.MailAttachments;
import ch.clubnesh.mail.MailOutbox;
import ch.clubnesh.mail.MailQuota;
import ch.clubnesh.mail.MailStatusListener;
import ch.clubnesh.mail.OutgoingMail;

/**
 * Payment reminders (level 1) and dunning letters (level 2) for overdue invoices (task 9.9): a PDF over the open
 * amount with the same reference, by e-mail or in a collective PDF. Members with "nie mahnen" are left out.
 */
@Service
@Transactional
public class ReminderService implements MailAttachments, MailStatusListener {

	static final String MAIL_KIND = "REMINDER";

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	/** Why an invoice got no reminder. */
	public enum Skip {
		NOT_FOUND, NOT_OPEN, NOT_OVERDUE, NEVER_REMIND, WRONG_LEVEL
	}

	public record Skipped(UUID invoiceId, Long number, String recipientName, Skip reason) {
	}

	public record Result(UUID batchId, int level, int emailed, int print, List<Skipped> skipped) {
	}

	public record ReminderRow(UUID id, UUID invoiceId, Long number, String recipientName, int level,
			LocalDate reminderDate, BigDecimal openAmount, String email, String deliveryStatus, String deliveryError,
			LocalDate expectedSendDate) {

		ReminderRow withExpectedSendDate(LocalDate date) {
			return new ReminderRow(id, invoiceId, number, recipientName, level, reminderDate, openAmount, email,
					deliveryStatus, deliveryError, date);
		}

	}

	private final JdbcClient jdbc;
	private final InvoiceService invoices;
	private final InvoicePdf pdf;
	private final MailOutbox outbox;
	private final MailQuota mailQuota;
	private final Audit audit;
	private final TransactionTemplate tx;
	private final Clock clock;

	ReminderService(JdbcClient jdbc, InvoiceService invoices, InvoicePdf pdf, MailOutbox outbox, MailQuota mailQuota,
			Audit audit, TransactionTemplate tx, Clock clock) {
		this.mailQuota = mailQuota;
		this.jdbc = jdbc;
		this.invoices = invoices;
		this.pdf = pdf;
		this.outbox = outbox;
		this.audit = audit;
		this.tx = tx;
		this.clock = clock;
	}

	/**
	 * Sends reminders of {@code level} for the selected invoices. Each invoice is checked again at sending time, so an
	 * invoice paid since the selection gets none.
	 */
	public Result send(List<UUID> invoiceIds, int level) {
		if (level != 1 && level != 2) {
			throw ApiException.validation("level", "error.reminder.level");
		}
		if (invoiceIds == null || invoiceIds.isEmpty()) {
			throw ApiException.validation("invoiceIds", "error.reminder.none");
		}
		LocalDate today = LocalDate.now(clock);
		UUID batch = UUID.randomUUID();
		int emailed = 0;
		int print = 0;
		var skipped = new ArrayList<Skipped>();
		for (UUID id : new LinkedHashSet<>(invoiceIds)) {
			record S(Long number, String recipientName, String status, BigDecimal openAmount, LocalDate dueDate,
					int reminderLevel, String recipientEmail, boolean neverRemind) {
			}
			var state = jdbc.sql("""
					SELECT i.number, i.recipient_name, i.status, s.open_amount, i.due_date, i.reminder_level,
					       i.recipient_email,
					       EXISTS (SELECT 1 FROM member m WHERE m.never_remind
					               AND (m.id = i.recipient_member_id
					                    OR m.id IN (SELECT member_id FROM invoice_member WHERE invoice_id = i.id))
					              ) AS never_remind
					FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
					WHERE i.id = ? FOR UPDATE OF i""")
				.param(id)
				.query(S.class)
				.optional();
			if (state.isEmpty()) {
				skipped.add(new Skipped(id, null, null, Skip.NOT_FOUND));
				continue;
			}
			S s = state.get();
			Skip reason = null;
			if (!"ISSUED".equals(s.status()) || s.openAmount().signum() <= 0) {
				reason = Skip.NOT_OPEN;
			}
			else if (!s.dueDate().isBefore(today)) {
				reason = Skip.NOT_OVERDUE;
			}
			else if (s.neverRemind()) {
				reason = Skip.NEVER_REMIND;
			}
			else if (level == 1 ? s.reminderLevel() != 0 : s.reminderLevel() != 1) {
				reason = Skip.WRONG_LEVEL;
			}
			if (reason != null) {
				skipped.add(new Skipped(id, s.number(), s.recipientName(), reason));
				continue;
			}
			boolean email = s.recipientEmail() != null && !s.recipientEmail().isBlank();
			UUID reminder = jdbc.sql("""
					INSERT INTO reminder (club_id, invoice_id, batch_id, level, reminder_date, open_amount, email,
					    delivery_status, created_by, created_at)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
				.params(TenantContext.require(), id, batch, level, today, s.openAmount(),
						email ? s.recipientEmail() : null, email ? "EMAIL_QUEUED" : "PRINT", CurrentUser.get().userId(),
						OffsetDateTime.now(clock))
				.query(UUID.class)
				.single();
			jdbc.sql("UPDATE invoice SET reminder_level = ?, last_reminder_date = ? WHERE id = ?")
				.params(level, today, id)
				.update();
			if (email) {
				queueMail(reminder, invoices.get(id), level);
				emailed++;
			}
			else {
				print++;
			}
		}
		audit.record(Audit.REMINDERS_SENT, level == 1 ? "Zahlungserinnerungen" : "Mahnungen",
				Map.of("batchId", batch.toString(), "emailed", emailed, "print", print, "skipped", skipped.size()));
		return new Result(batch, level, emailed, print, skipped);
	}

	private void queueMail(UUID reminderId, Invoice inv, int level) {
		String what = level == 1 ? "Zahlungserinnerung" : "Mahnung";
		String salutation = inv.recipient().salutation() == null || inv.recipient().salutation().isBlank()
				? "Guten Tag" : inv.recipient().salutation();
		String body = """
				%s

				Unsere Rechnung Nr. %d "%s" vom %s war am %s fällig. Leider ist noch ein Betrag von CHF %s offen.

				Im Anhang finden Sie die %s mit QR-Zahlteil. Falls Sie in der Zwischenzeit bezahlt haben, betrachten Sie dieses Schreiben bitte als gegenstandslos.

				Freundliche Grüsse
				%s""".formatted(salutation, inv.number(), inv.title(), DATE.format(inv.invoiceDate()),
				DATE.format(inv.dueDate()), InvoicePdf.money(inv.openAmount()), what, inv.snapshot().clubName());
		outbox.queue(new OutgoingMail(TenantContext.require(), MAIL_KIND, reminderId, inv.recipient().email(),
				inv.snapshot().clubContactEmail(), what + ": Rechnung " + inv.number() + " " + inv.title(), body));
	}

	@Transactional(readOnly = true)
	public List<ReminderRow> list(UUID batchId, UUID invoiceId) {
		List<ReminderRow> rows = jdbc.sql("""
				SELECT r.id, r.invoice_id, i.number, i.recipient_name, r.level, r.reminder_date, r.open_amount, r.email,
				       r.delivery_status, r.delivery_error, CAST(NULL AS date) AS expected_send_date
				FROM reminder r JOIN invoice i ON i.id = r.invoice_id
				WHERE (CAST(? AS uuid) IS NULL OR r.batch_id = ?) AND (CAST(? AS uuid) IS NULL OR r.invoice_id = ?)
				ORDER BY r.created_at DESC, i.number""")
			.params(batchId, batchId, invoiceId, invoiceId)
			.query(ReminderRow.class)
			.list();
		var expected = mailQuota.expectedDates(MAIL_KIND,
				rows.stream().filter(r -> "EMAIL_QUEUED".equals(r.deliveryStatus())).map(ReminderRow::id).toList());
		return expected.isEmpty() ? rows
				: rows.stream().map(r -> r.withExpectedSendDate(expected.get(r.id()))).toList();
	}

	/** The reminders of a batch that go by post, as one PDF. */
	@Transactional(readOnly = true)
	public byte[] printPdf(UUID batchId) {
		List<ReminderRow> rows = list(batchId, null);
		if (rows.isEmpty()) {
			throw ApiException.notFound("reminderBatch");
		}
		return InvoicePdf.merge(rows.stream()
			.filter(r -> "PRINT".equals(r.deliveryStatus()))
			.map(r -> pdf.render(invoices.get(r.invoiceId()), null, r.level()))
			.toList());
	}

	// ---------------------------------------------------------------- outbox

	@Override
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public List<Attachment> attachments(String kind, UUID refId, UUID clubId) {
		if (!MAIL_KIND.equals(kind) || refId == null || clubId == null) {
			return List.of();
		}
		return TenantContext.callAs(clubId, () -> tx.execute(s -> {
			record R(UUID invoiceId, int level) {
			}
			R r = jdbc.sql("SELECT invoice_id, level FROM reminder WHERE id = ?").param(refId).query(R.class).single();
			Invoice inv = invoices.get(r.invoiceId());
			String name = (r.level() == 1 ? "Zahlungserinnerung-" : "Mahnung-") + inv.number() + ".pdf";
			return List.of(new Attachment(name, "application/pdf", pdf.render(inv, null, r.level())));
		}));
	}

	@Override
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public void mailFinished(String kind, UUID refId, UUID clubId, boolean sent, String error) {
		if (!MAIL_KIND.equals(kind) || refId == null || clubId == null) {
			return;
		}
		TenantContext.runAs(clubId, () -> tx.executeWithoutResult(s -> jdbc.sql("""
				UPDATE reminder SET delivery_status = ?, delivery_error = ?
				WHERE id = ? AND delivery_status = 'EMAIL_QUEUED'""")
			.params(sent ? "EMAIL_SENT" : "EMAIL_FAILED", sent ? null : error, refId)
			.update()));
	}

}
