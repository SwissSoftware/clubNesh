package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.billing.InvoiceImportParser.Row;
import ch.clubnesh.billing.InvoiceImportParser.Target;
import ch.clubnesh.club.PaymentAccountService;
import ch.clubnesh.club.PaymentAccountService.Account;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Counters;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;
import ch.clubnesh.payment.PaymentService;

/**
 * Import of invoices from Clubdesk (spec invoice-import, design decisions 1 to 6): upload with preview, confirmation in
 * one transaction, protocol and undo. The uploaded file is kept only until it is confirmed or discarded, at most 24
 * hours ({@link #purgeExpiredContent}).
 */
@Service
@Transactional
public class InvoiceImportService {

	/** How the preview classifies a row. */
	public enum Action {
		NEW, ALREADY_IMPORTED, CONFLICT, SKIPPED, ERROR
	}

	/** Uploaded files are removed after this time even if the import was never confirmed. */
	static final Duration CONTENT_RETENTION = Duration.ofHours(24);

	private static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");

	/**
	 * One row of the preview.
	 *
	 * @param noMember no member of the club has the Clubdesk ID of the row
	 * @param messages reasons for skipped, conflicting and erroneous rows
	 */
	public record PreviewRow(int line, Action action, Long number, String recipientName, String title,
			BigDecimal amount, BigDecimal openAmount, String sourceStatus, Target target, LocalDate invoiceDate,
			LocalDate dueDate, String reference, String externalId, UUID memberId, String memberName, boolean noMember,
			List<String> messages) {
	}

	public record Preview(UUID id, String fileName, String charset, String separator, UUID accountId,
			String accountLabel, String accountIban, String accountHolderName, int rows, int newCount,
			int alreadyImported, int conflicts, int skipped, int errors, int noMember, BigDecimal openTotal,
			List<PreviewRow> lines) {
	}

	public record Protocol(UUID id, String fileName, String status, UUID accountId, String accountLabel,
			String userEmail, Integer rows, Integer newCount, Integer alreadyImported, Integer conflicts,
			Integer skipped, Integer errors, Integer noMember, BigDecimal openTotal, OffsetDateTime createdAt,
			OffsetDateTime confirmedAt, OffsetDateTime undoneAt) {
	}

	private final JdbcClient jdbc;
	private final InvoiceImportParser parser;
	private final PaymentAccountService accounts;
	private final PaymentService payments;
	private final Counters counters;
	private final Audit audit;
	private final Texts texts;
	private final Clock clock;

	InvoiceImportService(JdbcClient jdbc, InvoiceImportParser parser, PaymentAccountService accounts,
			PaymentService payments, Counters counters, Audit audit, Texts texts, Clock clock) {
		this.jdbc = jdbc;
		this.parser = parser;
		this.accounts = accounts;
		this.payments = payments;
		this.counters = counters;
		this.audit = audit;
		this.texts = texts;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- upload and preview

	/**
	 * Reads the file and keeps it for the confirmation. Without {@code accountId} the default account for invoices is
	 * used. QR references need an account with QR-IBAN; otherwise the import stops before the preview.
	 */
	public Preview upload(String fileName, byte[] content, UUID accountId) {
		Account account = account(accountId);
		InvoiceImportParser.Result parsed = parser.parse(content);
		requireQrIbanIfNeeded(parsed, account);
		var user = CurrentUser.get();
		String name = fileName == null || fileName.isBlank() ? "rechnungen.csv" : fileName;
		UUID id = jdbc.sql("""
				INSERT INTO invoice_import (club_id, format, file_name, file_hash, account_id, user_id, content, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), parser.format(), name, sha256(content), account.id(),
					user == null ? null : user.userId(), content, now())
			.query(UUID.class)
			.single();
		Preview preview = preview(id, name, parsed, account);
		storeCounts(id, preview);
		return preview;
	}

	@Transactional(readOnly = true)
	public Preview preview(UUID id) {
		Stored stored = pending(id);
		Account account = account(stored.accountId());
		return preview(id, stored.fileName(), parser.parse(stored.content()), account);
	}

	/** Discards a preview; nothing was written. */
	public void discard(UUID id) {
		pending(id);
		jdbc.sql("DELETE FROM invoice_import WHERE id = ?").param(id).update();
	}

	// ---------------------------------------------------------------- confirm

	/**
	 * Writes the new rows of the preview, computed again against the current data: issued (or cancelled) invoices with
	 * source CLUBDESK, one line each, the covered member, the takeover payment for the amount already paid; then raises
	 * the invoice counter and allocates payments that came in with these references before.
	 */
	public Protocol confirm(UUID id) {
		jdbc.sql("SELECT id FROM invoice_import WHERE id = ? FOR UPDATE").param(id).query(UUID.class).optional()
			.orElseThrow(() -> ApiException.notFound("import"));
		Stored stored = pending(id);
		Account account = account(stored.accountId());
		InvoiceImportParser.Result parsed = parser.parse(stored.content());
		requireQrIbanIfNeeded(parsed, account);
		Preview preview = preview(id, stored.fileName(), parsed, account);
		Map<Integer, Row> rows = new HashMap<>();
		parsed.rows().forEach(r -> rows.put(r.line(), r));

		UUID user = CurrentUser.get() == null ? null : CurrentUser.get().userId();
		long highest = 0;
		var references = new ArrayList<String>();
		for (PreviewRow p : preview.lines()) {
			if (p.action() != Action.NEW) {
				continue;
			}
			Row row = rows.get(p.line());
			UUID invoiceId = insertInvoice(id, row, p.memberId(), account, user);
			if (p.memberId() != null) {
				jdbc.sql("INSERT INTO invoice_member (club_id, invoice_id, member_id) VALUES (?, ?, ?)")
					.params(TenantContext.require(), invoiceId, p.memberId())
					.update();
			}
			if (row.target() != Target.CANCELLED && row.paid().signum() > 0) {
				insertTakeoverPayment(id, invoiceId, row, user);
			}
			highest = Math.max(highest, row.number());
			references.add(row.reference());
		}
		if (highest > 0) {
			counters.raiseTo(Counters.INVOICE, highest);
		}
		int allocated = payments.allocatePendingByReference(references);
		jdbc.sql("UPDATE invoice_import SET status = 'DONE', content = NULL, confirmed_at = ? WHERE id = ?")
			.params(now(), id)
			.update();
		storeCounts(id, preview);
		audit.record(Audit.INVOICE_IMPORT, stored.fileName(), Map.of("invoices", preview.newCount(), "alreadyImported",
				preview.alreadyImported(), "conflicts", preview.conflicts(), "skipped", preview.skipped(), "errors",
				preview.errors(), "openTotal", preview.openTotal().toPlainString(), "allocatedPayments", allocated));
		return protocol(id);
	}

	private UUID insertInvoice(UUID importId, Row row, UUID memberId, Account account, UUID user) {
		boolean cancelled = row.target() == Target.CANCELLED;
		var r = row.recipient();
		UUID invoiceId = jdbc.sql("""
				INSERT INTO invoice (club_id, status, number, reference, title, invoice_date, due_date, recipient_kind,
				    recipient_member_id, recipient_salutation, recipient_name, recipient_street, recipient_address_extra,
				    recipient_postal_code, recipient_city, recipient_country, recipient_email, shipping,
				    club_name, club_street, club_postal_code, club_city, club_contact_email, intro_text, closing_text,
				    account_id, account_iban, account_holder_name, account_holder_street, account_holder_postal_code,
				    account_holder_city, account_holder_country, total, delivery_status, reminder_level, issued_at,
				    cancelled_at, cancel_reason, created_by, source, import_id, external_id)
				SELECT c.id, ?, ?, ?, ?, ?, ?, 'MEMBER', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
				       c.name, c.street, c.postal_code, c.city, c.contact_email, c.invoice_intro, c.invoice_closing,
				       ?, ?, ?, ?, ?, ?, ?, ?, 'NONE', ?, ?, ?, ?, ?, 'CLUBDESK', ?, ?
				FROM club c WHERE c.id = ?
				RETURNING id""")
			.params(cancelled ? Invoices.CANCELLED : Invoices.ISSUED, row.number(), row.reference(), row.title(),
					row.invoiceDate(), row.dueDate(), memberId, r.salutation(), r.name(), r.street(), r.addressExtra(),
					r.postalCode(), r.city(), r.country(), r.email(), r.shipping(), account.id(), account.iban(),
					account.holderName(), account.holderStreet(), account.holderPostalCode(), account.holderCity(),
					account.holderCountry(), row.amount(), row.reminderLevel(),
					row.invoiceDate().atStartOfDay(ZURICH).toOffsetDateTime(), cancelled ? now() : null,
					cancelled ? texts.get("invoiceImport.cancelReason") : null, user, importId, row.externalId(),
					TenantContext.require())
			.query(UUID.class)
			.single();
		jdbc.sql("""
				INSERT INTO invoice_line (club_id, invoice_id, position, description, quantity, unit_price, amount, kind)
				VALUES (?, ?, 1, ?, 1, ?, ?, 'IMPORTED')""")
			.params(TenantContext.require(), invoiceId, row.title(), row.amount(), row.amount())
			.update();
		return invoiceId;
	}

	/** "Zahlung aus Clubdesk" over the amount already paid, fully allocated (design decision 2). */
	private void insertTakeoverPayment(UUID importId, UUID invoiceId, Row row, UUID user) {
		BigDecimal paid = row.paid();
		UUID paymentId = jdbc.sql("""
				INSERT INTO payment (club_id, source, method, kind, booking_date, amount, payer_name, message, dedup_key,
				    invoice_import_id, created_by, created_at)
				VALUES (?, 'CLUBDESK_IMPORT', 'clubdesk', 'PAYMENT', ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), row.paidDate(), paid, row.recipient().name(),
					texts.get("invoiceImport.takeoverPayment"), "clubdesk:" + row.number(), importId, user, now())
			.query(UUID.class)
			.single();
		jdbc.sql("""
				INSERT INTO payment_allocation (club_id, payment_id, invoice_id, amount, automatic, created_by, created_at)
				VALUES (?, ?, ?, ?, true, ?, ?)""")
			.params(TenantContext.require(), paymentId, invoiceId, paid, user, now())
			.update();
	}

	// ---------------------------------------------------------------- undo

	/**
	 * Removes the invoices and takeover payments of a confirmed import (design decision 6). Not possible once another
	 * payment is allocated to one of its invoices or a reminder was sent for one. The invoice counter stays.
	 */
	public Protocol undo(UUID id) {
		String status = jdbc.sql("SELECT status FROM invoice_import WHERE id = ? FOR UPDATE").param(id)
			.query(String.class).optional().orElseThrow(() -> ApiException.notFound("import"));
		if (!"DONE".equals(status)) {
			throw ApiException.conflict("error.invoiceImport.notDone");
		}
		List<Long> blocked = jdbc.sql("""
				SELECT i.number FROM invoice i
				WHERE i.import_id = ?
				  AND (EXISTS (SELECT 1 FROM payment_allocation pa JOIN payment p ON p.id = pa.payment_id
				               WHERE pa.invoice_id = i.id AND p.source <> 'CLUBDESK_IMPORT')
				       OR EXISTS (SELECT 1 FROM reminder r WHERE r.invoice_id = i.id))
				ORDER BY i.number""")
			.param(id)
			.query(Long.class)
			.list();
		if (!blocked.isEmpty()) {
			throw ApiException.conflict("error.invoiceImport.undoBlocked",
					String.join(", ", blocked.stream().map(String::valueOf).toList()))
				.with("code", "UNDO_BLOCKED")
				.with("invoiceNumbers", blocked);
		}
		int removedPayments = jdbc.sql("DELETE FROM payment WHERE invoice_import_id = ?").param(id).update();
		int removedInvoices = jdbc.sql("DELETE FROM invoice WHERE import_id = ?").param(id).update();
		jdbc.sql("UPDATE invoice_import SET status = 'UNDONE', undone_at = ?, undone_by = ? WHERE id = ?")
			.params(now(), CurrentUser.get() == null ? null : CurrentUser.get().userId(), id)
			.update();
		String fileName = jdbc.sql("SELECT file_name FROM invoice_import WHERE id = ?").param(id).query(String.class)
			.single();
		audit.record(Audit.INVOICE_IMPORT_UNDONE, fileName,
				Map.of("invoices", removedInvoices, "payments", removedPayments));
		return protocol(id);
	}

	// ---------------------------------------------------------------- protocol

	@Transactional(readOnly = true)
	public List<Protocol> protocols() {
		return jdbc.sql(PROTOCOL + " WHERE i.status <> 'PREVIEW' ORDER BY i.confirmed_at DESC, i.created_at DESC")
			.query(PROTOCOL_ROW)
			.list();
	}

	@Transactional(readOnly = true)
	public Protocol protocol(UUID id) {
		return jdbc.sql(PROTOCOL + " WHERE i.id = ?").param(id).query(PROTOCOL_ROW).optional()
			.orElseThrow(() -> ApiException.notFound("import"));
	}

	private static final String PROTOCOL = """
			SELECT i.id, i.file_name, i.status, i.account_id, a.label AS account_label, u.email AS user_email,
			       i.row_count, i.new_count, i.already_count, i.conflict_count, i.skipped_count, i.error_count,
			       i.no_member_count, i.open_total, i.created_at, i.confirmed_at, i.undone_at
			FROM invoice_import i
			LEFT JOIN payment_account a ON a.id = i.account_id
			LEFT JOIN app_user u ON u.id = i.user_id""";

	private static final RowMapper<Protocol> PROTOCOL_ROW = (rs, n) -> new Protocol(rs.getObject("id", UUID.class),
			rs.getString("file_name"), rs.getString("status"), rs.getObject("account_id", UUID.class),
			rs.getString("account_label"), rs.getString("user_email"), (Integer) rs.getObject("row_count"),
			(Integer) rs.getObject("new_count"), (Integer) rs.getObject("already_count"),
			(Integer) rs.getObject("conflict_count"), (Integer) rs.getObject("skipped_count"),
			(Integer) rs.getObject("error_count"), (Integer) rs.getObject("no_member_count"),
			rs.getBigDecimal("open_total"), rs.getObject("created_at", OffsetDateTime.class),
			rs.getObject("confirmed_at", OffsetDateTime.class), rs.getObject("undone_at", OffsetDateTime.class));

	// ---------------------------------------------------------------- retention

	/** Removes uploaded files older than 24 hours of the current club; called by {@link InvoiceImportCleanupJob}. */
	public int purgeExpiredContent() {
		return jdbc.sql("UPDATE invoice_import SET content = NULL WHERE content IS NOT NULL AND created_at < ?")
			.param(now().minus(CONTENT_RETENTION))
			.update();
	}

	// ---------------------------------------------------------------- analysis

	private record Existing(UUID id, Long number, String reference) {
	}

	private record MemberRef(UUID id, String name) {
	}

	private Preview preview(UUID id, String fileName, InvoiceImportParser.Result parsed, Account account) {
		List<Row> rows = parsed.rows();
		Long[] numbers = rows.stream().map(Row::number).filter(n -> n != null).toArray(Long[]::new);
		String[] references = rows.stream().map(Row::reference).filter(r -> r != null).toArray(String[]::new);
		String[] externalIds = rows.stream().map(Row::externalId).filter(r -> r != null).toArray(String[]::new);
		var byNumber = new HashMap<Long, Existing>();
		var byReference = new HashMap<String, Existing>();
		jdbc.sql("SELECT id, number, reference FROM invoice WHERE number = ANY(?) OR reference = ANY(?)")
			.params(numbers, references)
			.query(Existing.class)
			.list()
			.forEach(e -> {
				if (e.number() != null) {
					byNumber.put(e.number(), e);
				}
				if (e.reference() != null) {
					byReference.put(e.reference(), e);
				}
			});
		// Row-level security limits this to the members of the importing club.
		record M(String externalId, UUID id, String name) {
		}
		var members = new HashMap<String, MemberRef>();
		jdbc.sql("""
				SELECT external_id, id, coalesce(nullif(concat_ws(' ', last_name, first_name), ''), company) AS name
				FROM member WHERE external_id = ANY(?)""")
			.param(externalIds)
			.query(M.class)
			.list()
			.forEach(m -> members.put(m.externalId(), new MemberRef(m.id(), m.name())));

		var seenNumbers = new HashMap<Long, Integer>();
		var seenReferences = new HashMap<String, Integer>();
		var lines = new ArrayList<PreviewRow>();
		for (Row row : rows) {
			var messages = new ArrayList<String>();
			Action action;
			if (row.target() == Target.SKIPPED) {
				action = Action.SKIPPED;
				messages.add(texts.get("invoiceImport.skipped", row.sourceStatus().isEmpty() ? "–" : row.sourceStatus()));
			}
			else if (!row.valid()) {
				action = Action.ERROR;
				row.errors().forEach(e -> messages.add(texts.get(e)));
			}
			else {
				Integer earlier = seenNumbers.putIfAbsent(row.number(), row.line());
				if (earlier == null) {
					earlier = seenReferences.putIfAbsent(row.reference(), row.line());
				}
				else {
					seenReferences.putIfAbsent(row.reference(), row.line());
				}
				if (earlier != null) {
					action = Action.ERROR;
					messages.add(texts.get("error.invoiceImport.duplicateRow", earlier));
				}
				else {
					action = classify(row, byNumber.get(row.number()), byReference.get(row.reference()), messages);
				}
			}
			MemberRef member = row.externalId() == null ? null : members.get(row.externalId());
			lines.add(new PreviewRow(row.line(), action, row.number(), row.recipient().name(), row.title(),
					row.amount(), row.openAmount(), row.sourceStatus(), row.target(), row.invoiceDate(), row.dueDate(),
					row.reference(), row.externalId(), member == null ? null : member.id(),
					member == null ? null : member.name(), member == null, List.copyOf(messages)));
		}
		var counts = new LinkedHashMap<Action, Integer>();
		for (Action a : Action.values()) {
			counts.put(a, (int) lines.stream().filter(l -> l.action() == a).count());
		}
		int noMember = (int) lines.stream().filter(l -> l.action() == Action.NEW && l.noMember()).count();
		BigDecimal openTotal = lines.stream()
			.filter(l -> l.action() == Action.NEW && l.target() != Target.CANCELLED)
			.map(PreviewRow::openAmount)
			.reduce(BigDecimal.ZERO, BigDecimal::add)
			.setScale(2);
		return new Preview(id, fileName, parsed.charset(), parsed.separator(), account.id(), account.label(),
				account.iban(), account.holderName(), lines.size(), counts.get(Action.NEW),
				counts.get(Action.ALREADY_IMPORTED), counts.get(Action.CONFLICT), counts.get(Action.SKIPPED),
				counts.get(Action.ERROR), noMember, openTotal, lines);
	}

	/**
	 * Already imported: number and reference belong to the same existing invoice. Conflict: only one of them exists,
	 * or they belong to different invoices (spec "Duplikate und Konflikte verhindern").
	 */
	private Action classify(Row row, Existing withNumber, Existing withReference, List<String> messages) {
		if (withNumber == null && withReference == null) {
			return Action.NEW;
		}
		if (withNumber != null && withReference != null && withNumber.id().equals(withReference.id())) {
			return Action.ALREADY_IMPORTED;
		}
		if (withNumber != null) {
			messages.add(texts.get("invoiceImport.conflictNumber", row.number()));
		}
		if (withReference != null) {
			messages.add(withReference.number() == null ? texts.get("invoiceImport.conflictReferenceOther")
					: texts.get("invoiceImport.conflictReference", withReference.number()));
		}
		return Action.CONFLICT;
	}

	private void requireQrIbanIfNeeded(InvoiceImportParser.Result parsed, Account account) {
		boolean qr = parsed.rows().stream()
			.anyMatch(r -> r.target() != Target.SKIPPED && ClubdeskInvoiceCsvParser.isQrReference(r.reference()));
		if (qr && !account.qrIban()) {
			throw ApiException.validation("accountId", "error.invoiceImport.qrIbanRequired")
				.with("code", "QR_IBAN_REQUIRED");
		}
	}

	private Account account(UUID accountId) {
		if (accountId != null) {
			return accounts.get(accountId);
		}
		return accounts.defaultAccount()
			.orElseThrow(() -> ApiException.validation("accountId", "error.invoiceImport.account"));
	}

	private void storeCounts(UUID id, Preview p) {
		jdbc.sql("""
				UPDATE invoice_import SET row_count = ?, new_count = ?, already_count = ?, conflict_count = ?,
				    skipped_count = ?, error_count = ?, no_member_count = ?, open_total = ?
				WHERE id = ?""")
			.params(p.rows(), p.newCount(), p.alreadyImported(), p.conflicts(), p.skipped(), p.errors(), p.noMember(),
					p.openTotal(), id)
			.update();
	}

	private record Stored(String fileName, byte[] content, UUID accountId) {
	}

	/** An import still in preview whose file is still there. */
	private Stored pending(UUID id) {
		Stored stored = jdbc.sql("SELECT file_name, content, account_id, status FROM invoice_import WHERE id = ?")
			.param(id)
			.query((rs, n) -> {
				if (!"PREVIEW".equals(rs.getString("status"))) {
					throw ApiException.conflict("error.import.done");
				}
				return new Stored(rs.getString("file_name"), rs.getBytes("content"),
						rs.getObject("account_id", UUID.class));
			})
			.optional()
			.orElseThrow(() -> ApiException.notFound("import"));
		if (stored.content() == null) {
			throw ApiException.conflict("error.invoiceImport.expired").with("code", "EXPIRED");
		}
		return stored;
	}

	private static String sha256(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock);
	}

}
