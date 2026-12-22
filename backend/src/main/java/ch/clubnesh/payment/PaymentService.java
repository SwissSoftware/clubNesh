package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.payment.Payments.Allocation;
import ch.clubnesh.payment.Payments.AllocationInput;
import ch.clubnesh.payment.Payments.ManualPayment;
import ch.clubnesh.payment.Payments.OpenItem;
import ch.clubnesh.payment.Payments.OpenItems;
import ch.clubnesh.payment.Payments.Payment;
import ch.clubnesh.payment.Payments.ReviewReason;
import ch.clubnesh.payment.Payments.Suggestion;

/**
 * Payments after the import: automatic allocation by reference, the list "zu prüfen", suggestions, manual
 * allocation, settling, cash payments and open items (tasks 9.6 to 9.8).
 */
@Service
@Transactional
public class PaymentService {

	/** Minimum trigram similarity for a name match (pg_trgm). */
	static final double NAME_SIMILARITY = 0.4;

	private final JdbcClient jdbc;
	private final Audit audit;
	private final Clock clock;

	PaymentService(JdbcClient jdbc, Audit audit, Clock clock) {
		this.jdbc = jdbc;
		this.audit = audit;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- automatic allocation

	/**
	 * Allocates a new payment to the issued invoice with the same reference, up to its open amount.
	 *
	 * @return {@code true} if the payment is fully allocated; otherwise (rest or no match) it is to be reviewed
	 */
	boolean allocateByReference(UUID paymentId) {
		record P(BigDecimal amount, String reference) {
		}
		P p = jdbc.sql("SELECT amount, reference FROM payment WHERE id = ?").param(paymentId).query(P.class).single();
		if (p.reference() == null) {
			return false;
		}
		record I(UUID id, BigDecimal openAmount) {
		}
		var invoice = jdbc.sql("""
				SELECT i.id, s.open_amount FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
				WHERE i.reference = ? AND i.status = 'ISSUED'""")
			.param(normalizeReference(p.reference()))
			.query(I.class)
			.optional();
		if (invoice.isEmpty() || invoice.get().openAmount().signum() <= 0) {
			return false;
		}
		BigDecimal amount = p.amount().min(invoice.get().openAmount());
		insertAllocation(paymentId, invoice.get().id(), amount, true);
		return amount.compareTo(p.amount()) == 0;
	}

	/**
	 * Allocates payments that came in before their invoices existed, e.g. with the reference of a Clubdesk invoice
	 * imported later (spec invoice-import, design decision 5): every payment with one of {@code references} that has
	 * no allocation yet and is not settled.
	 *
	 * @return number of payments now allocated (fully or in part)
	 */
	public int allocatePendingByReference(Collection<String> references) {
		if (references.isEmpty()) {
			return 0;
		}
		List<UUID> pending = jdbc.sql("""
				SELECT p.id FROM payment p
				WHERE p.reference = ANY(?) AND p.kind = 'PAYMENT' AND p.settled_at IS NULL
				  AND NOT EXISTS (SELECT 1 FROM payment_allocation pa WHERE pa.payment_id = p.id)
				ORDER BY p.booking_date, p.created_at, p.id""")
			.param(references.stream().map(PaymentService::normalizeReference).toArray(String[]::new))
			.query(UUID.class)
			.list();
		int allocated = 0;
		for (UUID id : pending) {
			allocateByReference(id);
			if (jdbc.sql("SELECT count(*) FROM payment_allocation WHERE payment_id = ?").param(id).query(Long.class)
				.single() > 0) {
				allocated++;
			}
		}
		return allocated;
	}

	private void insertAllocation(UUID paymentId, UUID invoiceId, BigDecimal amount, boolean automatic) {
		UUID user = CurrentUser.get() == null ? null : CurrentUser.get().userId();
		jdbc.sql("""
				INSERT INTO payment_allocation (club_id, payment_id, invoice_id, amount, automatic, created_by, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (payment_id, invoice_id) DO UPDATE SET amount = payment_allocation.amount + excluded.amount""")
			.params(TenantContext.require(), paymentId, invoiceId, amount, automatic, user, now())
			.update();
	}

	// ---------------------------------------------------------------- reading

	private static final String SELECT = """
			SELECT p.*, a.label AS account_label, coalesce(al.allocated, 0) AS allocated, ri.status AS ref_status
			FROM payment p
			LEFT JOIN payment_account a ON a.id = p.account_id
			LEFT JOIN (SELECT payment_id, sum(amount) AS allocated FROM payment_allocation GROUP BY payment_id) al
			       ON al.payment_id = p.id
			LEFT JOIN invoice ri ON ri.reference = p.reference AND ri.status <> 'DRAFT'""";

	@Transactional(readOnly = true)
	public Payment get(UUID id) {
		Payment p = jdbc.sql(SELECT + " WHERE p.id = ?").param(id).query(this::payment).optional()
			.orElseThrow(() -> ApiException.notFound("payment"));
		return withAllocations(List.of(p)).getFirst();
	}

	@Transactional(readOnly = true)
	public List<Payment> list(boolean review, UUID importId, UUID invoiceId) {
		return list(review, importId, invoiceId, false);
	}

	/**
	 * @param review only payments "zu prüfen"
	 * @param importId only payments of this import
	 * @param clubdesk only the takeover payments of the Clubdesk invoice import ("aus Clubdesk"); without it they are
	 *        left out, except for the payments of one invoice (change import-clubdesk-invoices, design decision 2)
	 */
	@Transactional(readOnly = true)
	public List<Payment> list(boolean review, UUID importId, UUID invoiceId, boolean clubdesk) {
		List<Payment> all = jdbc.sql(SELECT + """
				 WHERE (CAST(? AS uuid) IS NULL OR p.import_id = ?)
				   AND (CAST(? AS uuid) IS NULL OR EXISTS (SELECT 1 FROM payment_allocation x
				                                           WHERE x.payment_id = p.id AND x.invoice_id = ?))
				   AND (CASE WHEN ? THEN p.source = 'CLUBDESK_IMPORT'
				             WHEN CAST(? AS uuid) IS NULL THEN p.source <> 'CLUBDESK_IMPORT'
				             ELSE true END)
				 ORDER BY p.booking_date DESC, p.created_at DESC, p.id""")
			.params(importId, importId, invoiceId, invoiceId, clubdesk, invoiceId)
			.query(this::payment)
			.list();
		if (review) {
			all = all.stream().filter(p -> p.reviewReason() != null).toList();
		}
		return withAllocations(all);
	}

	private Payment payment(ResultSet rs, int n) throws SQLException {
		BigDecimal amount = rs.getBigDecimal("amount");
		BigDecimal allocated = rs.getBigDecimal("allocated").setScale(2);
		BigDecimal remainder = amount.subtract(allocated);
		String kind = rs.getString("kind");
		OffsetDateTime settledAt = rs.getObject("settled_at", OffsetDateTime.class);
		String reference = rs.getString("reference");
		// Takeover payments from Clubdesk are fully allocated and never to be reviewed.
		ReviewReason reason = Payments.CLUBDESK_IMPORT.equals(rs.getString("source")) ? null
				: reviewReason(kind, settledAt != null, remainder, allocated, reference, rs.getString("ref_status"));
		return new Payment(rs.getObject("id", UUID.class), rs.getObject("import_id", UUID.class),
				rs.getObject("account_id", UUID.class), rs.getString("account_label"), rs.getString("source"),
				rs.getString("method"), kind, rs.getObject("booking_date", LocalDate.class), amount,
				rs.getBigDecimal("fee"), reference, rs.getString("payer_name"), rs.getString("payer_address"),
				rs.getString("phone"), rs.getString("email"), rs.getString("message"), rs.getString("external_id"),
				allocated, remainder, reason, rs.getString("settled_reason"), settledAt, List.of());
	}

	static ReviewReason reviewReason(String kind, boolean settled, BigDecimal remainder, BigDecimal allocated,
			String reference, String referenceInvoiceStatus) {
		if (Payments.COLLECTIVE_PAYOUT.equals(kind) || settled || remainder.signum() <= 0) {
			return null;
		}
		if (allocated.signum() > 0) {
			return ReviewReason.OVERPAYMENT;
		}
		if (reference == null) {
			return ReviewReason.NO_REFERENCE;
		}
		if (referenceInvoiceStatus == null) {
			return ReviewReason.FOREIGN_REFERENCE;
		}
		return "CANCELLED".equals(referenceInvoiceStatus) ? ReviewReason.CANCELLED_INVOICE : ReviewReason.ALREADY_PAID;
	}

	private List<Payment> withAllocations(List<Payment> payments) {
		if (payments.isEmpty()) {
			return payments;
		}
		UUID[] ids = payments.stream().map(Payment::id).toArray(UUID[]::new);
		record A(UUID paymentId, Allocation allocation) {
		}
		Map<UUID, List<Allocation>> byPayment = jdbc.sql("""
				SELECT pa.payment_id, pa.id, pa.invoice_id, i.number, i.recipient_name, i.title, pa.amount, pa.automatic
				FROM payment_allocation pa JOIN invoice i ON i.id = pa.invoice_id
				WHERE pa.payment_id = ANY(?) ORDER BY i.number""")
			.param(ids)
			.query((rs, n) -> new A(rs.getObject("payment_id", UUID.class),
					new Allocation(rs.getObject("id", UUID.class), rs.getObject("invoice_id", UUID.class),
							(Long) rs.getObject("number"), rs.getString("recipient_name"), rs.getString("title"),
							rs.getBigDecimal("amount"), rs.getBoolean("automatic"))))
			.list()
			.stream()
			.collect(Collectors.groupingBy(A::paymentId, Collectors.mapping(A::allocation, Collectors.toList())));
		return payments.stream()
			.map(p -> new Payment(p.id(), p.importId(), p.accountId(), p.accountLabel(), p.source(), p.method(),
					p.kind(), p.bookingDate(), p.amount(), p.fee(), p.reference(), p.payerName(), p.payerAddress(),
					p.phone(), p.email(), p.message(), p.externalId(), p.allocated(), p.remainder(), p.reviewReason(),
					p.settledReason(), p.settledAt(), byPayment.getOrDefault(p.id(), List.of())))
			.toList();
	}

	// ---------------------------------------------------------------- suggestions

	/**
	 * Open invoices for a payment, by score (design decision 9): phone in E.164 (+3), name of a member, household
	 * member or guardian of the invoice (+2), amount equal to the open amount (+1) or a part of it (+0.5).
	 */
	@Transactional(readOnly = true)
	public List<Suggestion> suggestions(UUID paymentId) {
		Payment p = get(paymentId);
		String name = p.payerName() != null ? p.payerName() : p.message();
		String normalizedName = name == null ? "" : name.replace(',', ' ').replace(';', ' ').toLowerCase(Locale.ROOT);
		record Candidate(UUID id, Long number, String recipientName, String title, BigDecimal openAmount,
				boolean phoneMatch, double nameSimilarity) {
		}
		List<Candidate> candidates = jdbc.sql("""
				WITH open_inv AS (
				    SELECT i.id, i.number, i.recipient_name, i.title, s.open_amount
				    FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
				    WHERE i.status = 'ISSUED' AND s.open_amount > 0),
				people AS (
				    SELECT im.invoice_id, im.member_id FROM invoice_member im JOIN open_inv o ON o.id = im.invoice_id
				    UNION
				    SELECT im.invoice_id, hm2.member_id FROM invoice_member im JOIN open_inv o ON o.id = im.invoice_id
				    JOIN household_member hm ON hm.member_id = im.member_id
				    JOIN household_member hm2 ON hm2.household_id = hm.household_id
				    UNION
				    SELECT im.invoice_id, g.linked_member_id FROM invoice_member im JOIN open_inv o ON o.id = im.invoice_id
				    JOIN guardian g ON g.member_id = im.member_id WHERE g.linked_member_id IS NOT NULL),
				contacts AS (
				    SELECT p.invoice_id, concat_ws(' ', m.first_name, m.last_name, m.company) AS name,
				           phone_e164(m.phone_mobile) AS phone1, phone_e164(m.phone_private) AS phone2
				    FROM people p JOIN member m ON m.id = p.member_id
				    UNION ALL
				    SELECT im.invoice_id, g.name, phone_e164(g.phone), NULL
				    FROM invoice_member im JOIN open_inv o ON o.id = im.invoice_id
				    JOIN guardian g ON g.member_id = im.member_id WHERE g.linked_member_id IS NULL
				    UNION ALL
				    SELECT o.id, o.recipient_name, NULL, NULL FROM open_inv o)
				SELECT o.id, o.number, o.recipient_name, o.title, o.open_amount,
				       coalesce(bool_or(CAST(? AS text) IS NOT NULL AND (c.phone1 = ? OR c.phone2 = ?)), false) AS phone_match,
				       coalesce(max(similarity(lower(coalesce(c.name, '')), ?)), 0) AS name_similarity
				FROM open_inv o JOIN contacts c ON c.invoice_id = o.id
				GROUP BY o.id, o.number, o.recipient_name, o.title, o.open_amount""")
			.params(p.phone(), p.phone(), p.phone(), normalizedName)
			.query(Candidate.class)
			.list();
		BigDecimal amount = p.remainder().signum() > 0 ? p.remainder() : p.amount();
		var result = new ArrayList<Suggestion>();
		for (Candidate c : candidates) {
			double score = 0;
			var reasons = new ArrayList<String>();
			if (c.phoneMatch()) {
				score += 3;
				reasons.add("PHONE");
			}
			if (!normalizedName.isBlank() && c.nameSimilarity() >= NAME_SIMILARITY) {
				score += 2;
				reasons.add("NAME");
			}
			int cmp = amount.compareTo(c.openAmount());
			if (cmp == 0) {
				score += 1;
				reasons.add("AMOUNT");
			}
			else if (cmp < 0) {
				score += 0.5;
				reasons.add("PARTIAL_AMOUNT");
			}
			if (score >= 1) {
				result.add(new Suggestion(c.id(), c.number(), c.recipientName(), c.title(), c.openAmount(), score,
						reasons));
			}
		}
		result.sort(Comparator.comparingDouble(Suggestion::score).reversed()
			.thenComparing(Suggestion::number, Comparator.nullsLast(Comparator.naturalOrder())));
		return result.stream().limit(10).toList();
	}

	// ---------------------------------------------------------------- manual allocation

	/** Allocates the payment to one or more invoices; without amount, as much as is open (at most the rest). */
	public Payment allocate(UUID paymentId, List<AllocationInput> allocations) {
		if (allocations == null || allocations.isEmpty()) {
			throw ApiException.validation("allocations", "error.payment.allocations");
		}
		jdbc.sql("SELECT id FROM payment WHERE id = ? FOR UPDATE").param(paymentId).query(UUID.class).optional()
			.orElseThrow(() -> ApiException.notFound("payment"));
		Payment p = get(paymentId);
		if (Payments.COLLECTIVE_PAYOUT.equals(p.kind())) {
			throw ApiException.conflict("error.payment.collectivePayout");
		}
		BigDecimal rest = p.remainder();
		for (AllocationInput in : allocations) {
			if (in.invoiceId() == null) {
				throw ApiException.validation("invoiceId", "error.payment.allocations");
			}
			record I(String status, BigDecimal openAmount) {
			}
			I inv = jdbc.sql("""
					SELECT i.status, s.open_amount FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
					WHERE i.id = ? FOR UPDATE OF i""")
				.param(in.invoiceId())
				.query(I.class)
				.optional()
				.orElseThrow(() -> ApiException.notFound("invoice"));
			if (!"ISSUED".equals(inv.status())) {
				throw ApiException.conflict("error.payment.invoiceNotIssued");
			}
			BigDecimal amount = in.amount() != null ? in.amount().setScale(2, java.math.RoundingMode.HALF_UP)
					: rest.min(inv.openAmount());
			if (amount.signum() <= 0) {
				throw ApiException.validation("amount", "error.payment.allocationAmount");
			}
			if (amount.compareTo(rest) > 0) {
				throw ApiException.validation("amount", "error.payment.moreThanPayment", rest.toPlainString());
			}
			if (amount.compareTo(inv.openAmount()) > 0) {
				throw ApiException.validation("amount", "error.payment.moreThanOpen", inv.openAmount().toPlainString());
			}
			insertAllocation(paymentId, in.invoiceId(), amount, false);
			rest = rest.subtract(amount);
		}
		return get(paymentId);
	}

	/** Removes an allocation; the payment is back in the list "zu prüfen". */
	public Payment unallocate(UUID paymentId, UUID invoiceId) {
		int removed = jdbc.sql("DELETE FROM payment_allocation WHERE payment_id = ? AND invoice_id = ?")
			.params(paymentId, invoiceId)
			.update();
		if (removed == 0) {
			throw ApiException.notFound("allocation");
		}
		jdbc.sql("UPDATE payment SET settled_reason = NULL, settled_at = NULL, settled_by = NULL WHERE id = ?")
			.param(paymentId)
			.update();
		return get(paymentId);
	}

	/** Marks a payment (or its rest) as done without invoice, e.g. a donation. */
	public Payment settle(UUID paymentId, String reason) {
		if (reason == null || reason.isBlank()) {
			throw ApiException.validation("reason", "error.payment.settleReason");
		}
		int updated = jdbc.sql("UPDATE payment SET settled_reason = ?, settled_at = ?, settled_by = ? WHERE id = ?")
			.params(reason.trim(), now(), CurrentUser.get().userId(), paymentId)
			.update();
		if (updated == 0) {
			throw ApiException.notFound("payment");
		}
		Payment p = get(paymentId);
		audit.record(Audit.PAYMENT_SETTLED, "Zahlung " + p.bookingDate() + " CHF " + p.amount().toPlainString(),
				Map.of("reason", reason.trim()));
		return p;
	}

	/** Undoes "erledigt". */
	public Payment unsettle(UUID paymentId) {
		jdbc.sql("UPDATE payment SET settled_reason = NULL, settled_at = NULL, settled_by = NULL WHERE id = ?")
			.param(paymentId)
			.update();
		return get(paymentId);
	}

	// ---------------------------------------------------------------- cash and manual payments

	/** A payment entered by the treasurer, e.g. cash at the training, allocated to the invoice. */
	public Payment manual(ManualPayment in) {
		if (in.invoiceId() == null) {
			throw ApiException.validation("invoiceId", "error.payment.allocations");
		}
		if (in.amount() == null || in.amount().signum() <= 0) {
			throw ApiException.validation("amount", "error.payment.allocationAmount");
		}
		LocalDate date = in.bookingDate() != null ? in.bookingDate() : LocalDate.now(clock);
		if (date.isAfter(LocalDate.now(clock))) {
			throw ApiException.validation("bookingDate", "error.payment.futureDate");
		}
		record I(Long number, String status, BigDecimal openAmount) {
		}
		I inv = jdbc.sql("""
				SELECT i.number, i.status, s.open_amount FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
				WHERE i.id = ? FOR UPDATE OF i""")
			.param(in.invoiceId())
			.query(I.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("invoice"));
		if (!"ISSUED".equals(inv.status())) {
			throw ApiException.conflict("error.payment.invoiceNotIssued");
		}
		if (in.accountId() != null && jdbc.sql("SELECT count(*) FROM payment_account WHERE id = ?")
			.param(in.accountId()).query(Long.class).single() == 0) {
			throw ApiException.notFound("account");
		}
		BigDecimal amount = in.amount().setScale(2, java.math.RoundingMode.HALF_UP);
		UUID id = jdbc.sql("""
				INSERT INTO payment (club_id, account_id, source, method, booking_date, amount, message, dedup_key,
				    created_by, created_at)
				VALUES (?, ?, 'MANUAL', ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), in.accountId(), in.accountId() == null ? "cash" : "bank", date, amount,
					blank(in.remark()), "manual:" + UUID.randomUUID(), CurrentUser.get().userId(), now())
			.query(UUID.class)
			.single();
		BigDecimal allocated = amount.min(inv.openAmount());
		if (allocated.signum() > 0) {
			insertAllocation(id, in.invoiceId(), allocated, false);
		}
		audit.record(Audit.PAYMENT_MANUAL, "Rechnung " + inv.number(),
				Map.of("amount", amount.toPlainString(), "cash", in.accountId() == null));
		return get(id);
	}

	// ---------------------------------------------------------------- open items

	/** Open, partly paid and overdue invoices with the sum of the open amounts (task 9.8). */
	@Transactional(readOnly = true)
	public OpenItems openItems(UUID runId, Integer reminderLevel, boolean overdueOnly) {
		LocalDate today = LocalDate.now(clock);
		List<OpenItem> items = jdbc.sql("""
				SELECT i.id, i.run_id, r.title AS run_title, i.number, i.recipient_name, i.title, i.total, s.paid,
				       s.open_amount, i.due_date, i.reminder_level, i.last_reminder_date
				FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
				LEFT JOIN invoice_run r ON r.id = i.run_id
				WHERE i.status = 'ISSUED' AND s.open_amount > 0
				  AND (CAST(? AS uuid) IS NULL OR i.run_id = ?)
				  AND (CAST(? AS integer) IS NULL OR i.reminder_level = ?)
				ORDER BY i.due_date, i.number""")
			.params(runId, runId, reminderLevel, reminderLevel)
			.query((rs, n) -> {
				LocalDate due = rs.getObject("due_date", LocalDate.class);
				BigDecimal paid = rs.getBigDecimal("paid");
				long days = Math.max(0, ChronoUnit.DAYS.between(due, today));
				String state = due.isBefore(today) ? "OVERDUE" : paid.signum() > 0 ? "PARTIAL" : "OPEN";
				return new OpenItem(rs.getObject("id", UUID.class), rs.getObject("run_id", UUID.class),
						rs.getString("run_title"), (Long) rs.getObject("number"), rs.getString("recipient_name"),
						rs.getString("title"), rs.getBigDecimal("total"), paid, rs.getBigDecimal("open_amount"), due,
						days, rs.getInt("reminder_level"), rs.getObject("last_reminder_date", LocalDate.class), state);
			})
			.list()
			.stream()
			.filter(i -> !overdueOnly || "OVERDUE".equals(i.state()))
			.toList();
		BigDecimal total = items.stream().map(OpenItem::openAmount).reduce(BigDecimal.ZERO, BigDecimal::add)
			.setScale(2);
		return new OpenItems(items, total, items.size());
	}

	static String normalizeReference(String reference) {
		return reference == null ? null : reference.replace(" ", "").toUpperCase(Locale.ROOT);
	}

	private OffsetDateTime now() {
		return OffsetDateTime.now(clock);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
