package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.billing.FeeCalculator.FeeAssignment;
import ch.clubnesh.billing.FeeCalculator.FeeMember;
import ch.clubnesh.billing.FeeCalculator.Input;
import ch.clubnesh.billing.FeeCalculator.Line;
import ch.clubnesh.billing.FeeCalculator.Result;
import ch.clubnesh.billing.FeeCalculator.Rule;
import ch.clubnesh.billing.Invoices.DraftInput;
import ch.clubnesh.billing.Invoices.Invoice;
import ch.clubnesh.billing.Invoices.LineInput;
import ch.clubnesh.billing.Invoices.Recipient;
import ch.clubnesh.billing.Invoices.Row;
import ch.clubnesh.billing.Invoices.Run;
import ch.clubnesh.billing.Invoices.RunCreated;
import ch.clubnesh.billing.Invoices.RunInput;
import ch.clubnesh.billing.Invoices.SingleInput;
import ch.clubnesh.billing.Invoices.Snapshot;
import ch.clubnesh.billing.Invoices.State;
import ch.clubnesh.club.PaymentAccountService;
import ch.clubnesh.club.PaymentAccountService.Account;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Counters;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.mail.MailOutbox;
import ch.clubnesh.mail.MailQuota;
import ch.clubnesh.mail.OutgoingMail;
import ch.clubnesh.member.MemberService;

/**
 * Invoices (spec membership-billing, design decision 7): drafts from the fee calculation or by hand, issue with a
 * gapless number, payment reference and frozen snapshot, sending by e-mail through the outbox, cancellation.
 */
@Service
@Transactional
public class InvoiceService {

	/** Outbox kind of invoice mails; the PDF is attached when the mail is sent. */
	public static final String MAIL_KIND = "INVOICE";

	static final String EMAIL_QUEUED = "EMAIL_QUEUED";

	static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private final JdbcClient jdbc;
	private final FeeService fees;
	private final Counters counters;
	private final PaymentAccountService accounts;
	private final MailOutbox outbox;
	private final MailQuota mailQuota;
	private final Audit audit;
	private final Clock clock;

	InvoiceService(JdbcClient jdbc, FeeService fees, Counters counters, PaymentAccountService accounts,
			MailOutbox outbox, MailQuota mailQuota, Audit audit, Clock clock) {
		this.jdbc = jdbc;
		this.mailQuota = mailQuota;
		this.fees = fees;
		this.counters = counters;
		this.accounts = accounts;
		this.outbox = outbox;
		this.audit = audit;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- reading

	static final String SELECT = """
			SELECT i.*, s.paid, s.open_amount, s.last_payment_date
			FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id""";

	@Transactional(readOnly = true)
	public Invoice get(UUID id) {
		return jdbc.sql(SELECT + " WHERE i.id = ?").param(id).query(this::invoice).optional()
			.orElseThrow(() -> ApiException.notFound("invoice"));
	}

	@Transactional(readOnly = true)
	public List<Invoice> ofRun(UUID runId) {
		return jdbc.sql(SELECT + " WHERE i.run_id = ? ORDER BY i.number NULLS LAST, lower(i.recipient_name), i.id")
			.param(runId).query(this::invoice).list();
	}

	/** Filters: state (also OVERDUE), run, invoice date period, text in recipient or title. */
	@Transactional(readOnly = true)
	public List<Row> list(String state, UUID runId, LocalDate from, LocalDate to, String q) {
		LocalDate today = today();
		List<Row> rows = jdbc.sql("""
				SELECT i.id, i.run_id, r.title AS run_title, i.number, i.recipient_name, i.title, i.total, s.paid,
				       s.open_amount, i.due_date, i.status, i.delivery_status, i.reminder_level
				FROM invoice i JOIN invoice_payment_state s ON s.invoice_id = i.id
				LEFT JOIN invoice_run r ON r.id = i.run_id
				WHERE (CAST(? AS uuid) IS NULL OR i.run_id = ?)
				  AND (CAST(? AS date) IS NULL OR i.invoice_date >= ?)
				  AND (CAST(? AS date) IS NULL OR i.invoice_date <= ?)
				  AND (CAST(? AS text) IS NULL OR lower(i.recipient_name || ' ' || i.title || ' ' || coalesce(i.number::text, ''))
				       LIKE '%' || lower(?) || '%')
				ORDER BY i.number DESC NULLS FIRST, lower(i.recipient_name)""")
			.params(runId, runId, from, from, to, to, blank(q), blank(q))
			.query((rs, n) -> new Row(rs.getObject("id", UUID.class), rs.getObject("run_id", UUID.class),
					rs.getString("run_title"), (Long) rs.getObject("number"), rs.getString("recipient_name"),
					rs.getString("title"), rs.getBigDecimal("total"), rs.getBigDecimal("paid"),
					rs.getBigDecimal("open_amount"), rs.getObject("due_date", LocalDate.class), rs.getString("status"),
					state(rs.getString("status"), rs.getBigDecimal("total"), rs.getBigDecimal("paid"),
							rs.getObject("due_date", LocalDate.class), today),
					rs.getString("delivery_status"), rs.getInt("reminder_level"), null))
			.list()
			.stream()
			.filter(r -> state == null || state.isBlank() || r.state().name().equals(state))
			.toList();
		var expected = mailQuota.expectedDates(MAIL_KIND,
				rows.stream().filter(r -> EMAIL_QUEUED.equals(r.deliveryStatus())).map(Row::id).toList());
		return expected.isEmpty() ? rows
				: rows.stream().map(r -> r.withExpectedSendDate(expected.get(r.id()))).toList();
	}

	static State state(String status, BigDecimal total, BigDecimal paid, LocalDate due, LocalDate today) {
		if (Invoices.DRAFT.equals(status)) {
			return State.DRAFT;
		}
		if (Invoices.CANCELLED.equals(status)) {
			return State.CANCELLED;
		}
		if (paid.compareTo(total) >= 0) {
			return State.PAID;
		}
		if (due.isBefore(today)) {
			return State.OVERDUE;
		}
		return paid.signum() > 0 ? State.PARTIAL : State.OPEN;
	}

	private Invoice invoice(ResultSet rs, int n) throws SQLException {
		UUID id = rs.getObject("id", UUID.class);
		var recipient = new Recipient(rs.getString("recipient_kind"), rs.getObject("recipient_member_id", UUID.class),
				rs.getObject("household_id", UUID.class), rs.getString("recipient_salutation"),
				rs.getString("recipient_name"), rs.getString("recipient_attention"), rs.getString("recipient_street"),
				rs.getString("recipient_address_extra"), rs.getString("recipient_postal_code"),
				rs.getString("recipient_city"), rs.getString("recipient_country"), rs.getString("recipient_email"),
				rs.getString("shipping"));
		var snapshot = new Snapshot(rs.getString("club_name"), rs.getString("club_street"),
				rs.getString("club_postal_code"), rs.getString("club_city"), rs.getString("club_contact_email"),
				rs.getString("intro_text"), rs.getString("closing_text"), rs.getObject("account_id", UUID.class),
				rs.getString("account_iban"), rs.getString("account_holder_name"),
				rs.getString("account_holder_street"), rs.getString("account_holder_postal_code"),
				rs.getString("account_holder_city"), rs.getString("account_holder_country"));
		String status = rs.getString("status");
		BigDecimal total = rs.getBigDecimal("total");
		BigDecimal paid = rs.getBigDecimal("paid");
		LocalDate due = rs.getObject("due_date", LocalDate.class);
		return new Invoice(id, rs.getObject("run_id", UUID.class), status, state(status, total, paid, due, today()),
				(Long) rs.getObject("number"), rs.getString("reference"), rs.getString("title"),
				rs.getObject("invoice_date", LocalDate.class), due, recipient, snapshot, lines(id), members(id), total,
				paid, rs.getBigDecimal("open_amount"), rs.getObject("last_payment_date", LocalDate.class),
				rs.getString("delivery_status"), rs.getString("delivery_error"),
				rs.getObject("issued_at", OffsetDateTime.class), rs.getObject("cancelled_at", OffsetDateTime.class),
				rs.getString("cancel_reason"), rs.getInt("reminder_level"),
				EMAIL_QUEUED.equals(rs.getString("delivery_status"))
						? mailQuota.expectedDates(MAIL_KIND, List.of(id)).get(id) : null);
	}

	private List<Invoices.Line> lines(UUID invoiceId) {
		return jdbc.sql("""
				SELECT position, description, quantity, unit_price, amount, kind FROM invoice_line
				WHERE invoice_id = ? ORDER BY position""")
			.param(invoiceId)
			.query(Invoices.Line.class)
			.list();
	}

	private List<UUID> members(UUID invoiceId) {
		return jdbc.sql("SELECT member_id FROM invoice_member WHERE invoice_id = ? ORDER BY member_id").param(invoiceId)
			.query(UUID.class).list();
	}

	// ---------------------------------------------------------------- runs

	@Transactional(readOnly = true)
	public List<Run> runs() {
		return jdbc.sql("SELECT id FROM invoice_run ORDER BY created_at DESC").query(UUID.class).list().stream()
			.map(this::run).toList();
	}

	@Transactional(readOnly = true)
	public Run run(UUID id) {
		record R(UUID id, String title, LocalDate referenceDate, LocalDate invoiceDate, LocalDate dueDate,
				UUID[] groupIds, String status, int issueTotal, int issueDone, String issueError,
				OffsetDateTime createdAt, OffsetDateTime issuedAt) {
		}
		R r = jdbc.sql("""
				SELECT id, title, reference_date, invoice_date, due_date, group_ids, status, issue_total, issue_done,
				       issue_error, created_at, issued_at FROM invoice_run WHERE id = ?""")
			.param(id)
			.query((rs, n) -> new R(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class),
					rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class),
					(UUID[]) rs.getArray(6).getArray(), rs.getString(7), rs.getInt(8), rs.getInt(9), rs.getString(10),
					rs.getObject(11, OffsetDateTime.class), rs.getObject(12, OffsetDateTime.class)))
			.optional()
			.orElseThrow(() -> ApiException.notFound("run"));
		Map<String, Object> c = jdbc.sql("""
				SELECT count(*) FILTER (WHERE status = 'DRAFT') AS drafts,
				       count(*) FILTER (WHERE status = 'ISSUED') AS issued,
				       count(*) FILTER (WHERE delivery_status IN ('EMAIL_QUEUED', 'EMAIL_SENT')) AS emails,
				       count(*) FILTER (WHERE delivery_status = 'PRINT' AND status <> 'CANCELLED') AS print,
				       count(*) FILTER (WHERE delivery_status = 'EMAIL_FAILED') AS failed,
				       coalesce(sum(total) FILTER (WHERE status <> 'CANCELLED'), 0) AS total,
				       count(*) FILTER (WHERE status = 'DRAFT' AND shipping = 'EMAIL'
				                        AND coalesce(recipient_email, '') <> '') AS draft_emails
				FROM invoice WHERE run_id = ?""")
			.param(id)
			.query()
			.singleRow();
		return new Run(r.id(), r.title(), r.referenceDate(), r.invoiceDate(), r.dueDate(), List.of(r.groupIds()),
				r.status(), r.issueTotal(), r.issueDone(), r.issueError(), num(c.get("drafts")), num(c.get("issued")),
				num(c.get("emails")), num(c.get("print")), num(c.get("failed")), (BigDecimal) c.get("total"),
				r.createdAt(), r.issuedAt(), num(c.get("draft_emails")));
	}

	/**
	 * Creates a run with one draft per recipient of the fee calculation. Members who already have a not cancelled
	 * invoice with the same title are left out, so running it again only bills new members.
	 */
	public RunCreated createRun(RunInput in) {
		var error = ApiException.validation();
		if (in.title() == null || in.title().isBlank()) {
			error.field("title", "error.invoice.title");
		}
		if (in.referenceDate() == null) {
			error.field("referenceDate", "error.fee.referenceDate");
		}
		dates(error, in.invoiceDate(), in.dueDate());
		if (in.groupIds() == null || in.groupIds().isEmpty()) {
			error.field("groupIds", "error.fee.groups");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		String title = in.title().trim();
		Input input = fees.input(in.referenceDate(), Set.copyOf(in.groupIds()));
		Set<UUID> billed = new HashSet<>(jdbc.sql("""
				SELECT im.member_id FROM invoice_member im JOIN invoice i ON i.id = im.invoice_id
				WHERE i.title = ? AND i.status <> 'CANCELLED'""").param(title).query(UUID.class).list());
		List<FeeMember> open = input.members().stream().filter(m -> !billed.contains(m.id())).toList();
		int skipped = (int) input.members().stream().filter(m -> billed.contains(m.id())).count();
		Result result = FeeCalculator.calculate(new Input(input.referenceDate(), input.selectedGroups(),
				input.groups(), input.functions(), open, input.households(), input.pendingSuggestions(),
				input.rules()));

		UUID runId = jdbc.sql("""
				INSERT INTO invoice_run (club_id, title, reference_date, invoice_date, due_date, group_ids, created_by)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), title, in.referenceDate(), in.invoiceDate(), in.dueDate(),
					in.groupIds().toArray(UUID[]::new), CurrentUser.get().userId())
			.query(UUID.class)
			.single();
		for (FeeAssignment a : result.assignments()) {
			Recipient recipient = a.rule() == Rule.PACKAGE ? householdRecipient(a.householdId(), a.recipientMemberId())
					: a.child() ? childRecipient(a.recipientMemberId()) : memberRecipient(a.recipientMemberId());
			var lines = a.lines().stream()
				.map(l -> new LineInput(l.description(), BigDecimal.ONE, l.amount()))
				.toList();
			UUID id = insertDraft(runId, title, in.invoiceDate(), in.dueDate(), recipient);
			writeLines(id, lines, a.lines().stream().map(Line::kind).map(Enum::name).toList());
			for (UUID member : a.memberIds()) {
				jdbc.sql("INSERT INTO invoice_member (club_id, invoice_id, member_id) VALUES (?, ?, ?)")
					.params(TenantContext.require(), id, member)
					.update();
			}
		}
		audit.record(Audit.INVOICE_RUN, title, Map.of("runId", runId.toString(), "drafts",
				result.assignments().size(), "skippedMembers", skipped));
		var preview = fees.preview(in.referenceDate(), Set.copyOf(in.groupIds()));
		return new RunCreated(run(runId), result.assignments().size(), skipped, preview.reviews());
	}

	/** Deletes a run that has no issued invoices. */
	public void deleteRun(UUID runId) {
		run(runId);
		long issued = jdbc.sql("SELECT count(*) FROM invoice WHERE run_id = ? AND status <> 'DRAFT'").param(runId)
			.query(Long.class).single();
		if (issued > 0) {
			throw ApiException.conflict("error.invoice.runIssued");
		}
		jdbc.sql("DELETE FROM invoice_run WHERE id = ?").param(runId).update();
	}

	// ---------------------------------------------------------------- recipients

	record MemberAddress(UUID id, String salutation, String firstName, String lastName, String company, String street,
			String addressExtra, String postalCode, String city, String country, String email, String shipping) {

		String name() {
			return MemberService.displayName(firstName, lastName, company);
		}

	}

	private MemberAddress address(UUID memberId) {
		return jdbc.sql("""
				SELECT id, salutation, first_name, last_name, company, street, address_extra, postal_code, city, country,
				       email, shipping FROM member WHERE id = ?""")
			.param(memberId)
			.query(MemberAddress.class)
			.optional()
			.orElseThrow(() -> ApiException.validation("memberId", "error.member.unknown"));
	}

	/** The member himself; companies by their name. */
	Recipient memberRecipient(UUID memberId) {
		MemberAddress m = address(memberId);
		String person = (nz(m.firstName()) + " " + nz(m.lastName())).trim();
		String name = m.company() != null && !m.company().isBlank() && person.isEmpty() ? m.company() : person;
		String attention = m.company() != null && !m.company().isBlank() && !person.isEmpty() ? m.company() : null;
		return new Recipient("MEMBER", m.id(), null, greeting(m.salutation(), m.lastName(), m.company()),
				attention == null ? name : attention, attention == null ? null : person, m.street(), m.addressExtra(),
				m.postalCode(), m.city(), m.country(), m.email(), m.shipping());
	}

	/**
	 * A child's invoice goes to the first guardian (a linked member with his own data); without guardian to the
	 * child's address with "An die Eltern von ...".
	 */
	Recipient childRecipient(UUID childId) {
		MemberAddress child = address(childId);
		record G(UUID linkedMemberId, String relation, String name, String email, String street, String postalCode,
				String city) {
		}
		var guardian = jdbc.sql("""
				SELECT linked_member_id, relation, name, email, street, postal_code, city FROM guardian
				WHERE member_id = ? ORDER BY position LIMIT 1""")
			.param(childId)
			.query(G.class)
			.optional();
		if (guardian.isPresent() && guardian.get().linkedMemberId() != null) {
			Recipient r = memberRecipient(guardian.get().linkedMemberId());
			return new Recipient("MEMBER", childId, null, r.salutation(), r.name(), r.attention(), r.street(),
					r.addressExtra(), r.postalCode(), r.city(), r.country(), r.email(), child.shipping());
		}
		if (guardian.isPresent()) {
			G g = guardian.get();
			boolean ownAddress = g.street() != null && !g.street().isBlank() && g.city() != null;
			return new Recipient("MEMBER", childId, null, "Guten Tag " + g.name(), g.name(), null,
					ownAddress ? g.street() : child.street(), ownAddress ? null : child.addressExtra(),
					ownAddress ? g.postalCode() : child.postalCode(), ownAddress ? g.city() : child.city(),
					child.country(), g.email() != null && !g.email().isBlank() ? g.email() : child.email(),
					child.shipping());
		}
		String full = (nz(child.firstName()) + " " + nz(child.lastName())).trim();
		return new Recipient("MEMBER", childId, null, "Liebe Eltern", "An die Eltern von " + full, null,
				child.street(), child.addressExtra(), child.postalCode(), child.city(), child.country(), child.email(),
				child.shipping());
	}

	/** The household's recipient (falls back to the given member). */
	Recipient householdRecipient(UUID householdId, UUID fallbackMember) {
		UUID recipient = householdId == null ? fallbackMember
				: jdbc.sql("SELECT recipient_member_id FROM household WHERE id = ?").param(householdId)
					.query(UUID.class).optional().orElse(fallbackMember);
		Recipient r = memberRecipient(recipient == null ? fallbackMember : recipient);
		return new Recipient("HOUSEHOLD", r.memberId(), householdId, r.salutation(), r.name(), r.attention(),
				r.street(), r.addressExtra(), r.postalCode(), r.city(), r.country(), r.email(), r.shipping());
	}

	private static String greeting(String salutation, String lastName, String company) {
		String s = salutation == null ? "" : salutation.trim();
		if (lastName != null && !lastName.isBlank()) {
			if (s.equalsIgnoreCase("Frau")) {
				return "Sehr geehrte Frau " + lastName.trim();
			}
			if (s.equalsIgnoreCase("Herr")) {
				return "Sehr geehrter Herr " + lastName.trim();
			}
		}
		return "Sehr geehrte Damen und Herren";
	}

	// ---------------------------------------------------------------- drafts

	/** A single invoice outside a run (member, company or household). */
	public Invoice createSingle(SingleInput in) {
		var error = ApiException.validation();
		if (in.title() == null || in.title().isBlank()) {
			error.field("title", "error.invoice.title");
		}
		if ((in.memberId() == null) == (in.householdId() == null)) {
			error.field("memberId", "error.invoice.recipient");
		}
		dates(error, in.invoiceDate(), in.dueDate());
		validateLines(error, in.lines());
		if (error.hasFieldErrors()) {
			throw error;
		}
		Recipient recipient;
		if (in.householdId() != null) {
			UUID first = jdbc.sql("""
					SELECT hm.member_id FROM household_member hm JOIN member m ON m.id = hm.member_id
					WHERE hm.household_id = ? ORDER BY m.birth_date NULLS LAST, m.number LIMIT 1""")
				.param(in.householdId())
				.query(UUID.class)
				.optional()
				.orElseThrow(() -> ApiException.validation("householdId", "error.invoice.recipient"));
			recipient = householdRecipient(in.householdId(), first);
		}
		else {
			recipient = memberRecipient(in.memberId());
		}
		UUID id = insertDraft(null, in.title().trim(), in.invoiceDate(), in.dueDate(), recipient);
		writeLines(id, in.lines(), null);
		if (in.memberId() != null) {
			jdbc.sql("INSERT INTO invoice_member (club_id, invoice_id, member_id) VALUES (?, ?, ?)")
				.params(TenantContext.require(), id, in.memberId())
				.update();
		}
		return get(id);
	}

	/** Changes a draft; issued invoices can only be cancelled. */
	public Invoice updateDraft(UUID id, DraftInput in) {
		Invoice inv = requireDraft(id);
		var error = ApiException.validation();
		LocalDate invoiceDate = in.invoiceDate() == null ? inv.invoiceDate() : in.invoiceDate();
		LocalDate dueDate = in.dueDate() == null ? inv.dueDate() : in.dueDate();
		dates(error, invoiceDate, dueDate);
		if (in.title() != null && in.title().isBlank()) {
			error.field("title", "error.invoice.title");
		}
		if (in.lines() != null) {
			validateLines(error, in.lines());
		}
		if (in.shipping() != null && !Set.of("EMAIL", "POST").contains(in.shipping())) {
			error.field("shipping", "error.member.shipping");
		}
		if (in.recipientName() != null && in.recipientName().isBlank()) {
			error.field("recipientName", "error.invoice.recipientName");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		Recipient r = inv.recipient();
		jdbc.sql("""
				UPDATE invoice SET title = ?, invoice_date = ?, due_date = ?, recipient_name = ?, recipient_attention = ?,
				       recipient_street = ?, recipient_postal_code = ?, recipient_city = ?, recipient_email = ?, shipping = ?
				WHERE id = ?""")
			.params(in.title() == null ? inv.title() : in.title().trim(), invoiceDate, dueDate,
					in.recipientName() == null ? r.name() : in.recipientName().trim(),
					in.recipientAttention() == null ? r.attention() : blank(in.recipientAttention()),
					in.recipientStreet() == null ? r.street() : blank(in.recipientStreet()),
					in.recipientPostalCode() == null ? r.postalCode() : blank(in.recipientPostalCode()),
					in.recipientCity() == null ? r.city() : blank(in.recipientCity()),
					in.recipientEmail() == null ? r.email() : blank(in.recipientEmail()),
					in.shipping() == null ? r.shipping() : in.shipping(), id)
			.update();
		if (in.lines() != null) {
			jdbc.sql("DELETE FROM invoice_line WHERE invoice_id = ?").param(id).update();
			List<String> kinds = new ArrayList<>();
			for (LineInput l : in.lines()) {
				// Keep the kind of an unchanged generated line (e.g. PACKAGE), new lines are manual.
				kinds.add(inv.lines().stream().filter(old -> old.description().equals(l.description().trim()))
					.map(Invoices.Line::kind).findFirst().orElse("MANUAL"));
			}
			writeLines(id, in.lines(), kinds);
		}
		return get(id);
	}

	public void deleteDraft(UUID id) {
		requireDraft(id);
		jdbc.sql("DELETE FROM invoice WHERE id = ?").param(id).update();
	}

	private Invoice requireDraft(UUID id) {
		Invoice inv = get(id);
		if (!Invoices.DRAFT.equals(inv.status())) {
			throw ApiException.conflict("error.invoice.notDraft").with("code", "ONLY_CANCEL");
		}
		return inv;
	}

	private UUID insertDraft(UUID runId, String title, LocalDate invoiceDate, LocalDate dueDate, Recipient r) {
		return jdbc.sql("""
				INSERT INTO invoice (club_id, run_id, title, invoice_date, due_date, recipient_kind, recipient_member_id,
				    household_id, recipient_salutation, recipient_name, recipient_attention, recipient_street,
				    recipient_address_extra, recipient_postal_code, recipient_city, recipient_country, recipient_email,
				    shipping, created_by)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), runId, title, invoiceDate, dueDate, r.kind(), r.memberId(),
					r.householdId(), r.salutation(), r.name(), r.attention(), r.street(), r.addressExtra(),
					r.postalCode(), r.city(), r.country(), blank(r.email()), r.shipping() == null ? "EMAIL" : r.shipping(),
					CurrentUser.get().userId())
			.query(UUID.class)
			.single();
	}

	private void writeLines(UUID invoiceId, List<LineInput> lines, List<String> kinds) {
		BigDecimal total = BigDecimal.ZERO;
		int position = 1;
		for (int i = 0; i < lines.size(); i++) {
			LineInput l = lines.get(i);
			BigDecimal qty = l.quantity() == null ? BigDecimal.ONE : l.quantity();
			BigDecimal amount = qty.multiply(l.unitPrice()).setScale(2, RoundingMode.HALF_UP);
			jdbc.sql("""
					INSERT INTO invoice_line (club_id, invoice_id, position, description, quantity, unit_price, amount, kind)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?)""")
				.params(TenantContext.require(), invoiceId, position++, l.description().trim(), qty,
						l.unitPrice().setScale(2, RoundingMode.HALF_UP), amount, kinds == null ? "MANUAL" : kinds.get(i))
				.update();
			total = total.add(amount);
		}
		jdbc.sql("UPDATE invoice SET total = ? WHERE id = ?").params(total, invoiceId).update();
	}

	private static void validateLines(ApiException error, List<LineInput> lines) {
		if (lines == null || lines.isEmpty()) {
			error.field("lines", "error.invoice.lines");
			return;
		}
		for (LineInput l : lines) {
			if (l.description() == null || l.description().isBlank() || l.unitPrice() == null
					|| (l.quantity() != null && l.quantity().signum() <= 0)) {
				error.field("lines", "error.invoice.line");
				return;
			}
		}
	}

	private static void dates(ApiException error, LocalDate invoiceDate, LocalDate dueDate) {
		if (invoiceDate == null) {
			error.field("invoiceDate", "error.training.required");
		}
		if (dueDate == null) {
			error.field("dueDate", "error.training.required");
		}
		else if (invoiceDate != null && dueDate.isBefore(invoiceDate)) {
			error.field("dueDate", "error.invoice.dueDate");
		}
	}

	// ---------------------------------------------------------------- issue

	/** The default account for invoices, or a 409 that points to the club settings. */
	Account requireDefaultAccount() {
		return accounts.defaultAccount()
			.orElseThrow(() -> ApiException.conflict("error.invoice.noAccount").with("code", "NO_DEFAULT_ACCOUNT"));
	}

	/** Issues and sends a single draft. */
	public Invoice issueSingle(UUID id) {
		requireDraft(id);
		Account account = requireDefaultAccount();
		issue(id, account);
		deliver(id);
		return get(id);
	}

	/**
	 * Gives a draft its number and reference and freezes the club and account data. The number is taken from the
	 * club's counter, locked until the transaction ends, so numbers stay gapless.
	 */
	void issue(UUID id, Account account) {
		long number = counters.take(Counters.INVOICE);
		String reference = account.qrIban() ? PaymentReferences.qrReference(account.referencePrefix(), number)
				: PaymentReferences.creditorReference(number);
		int updated = jdbc.sql("""
				UPDATE invoice i SET status = 'ISSUED', number = ?, reference = ?, issued_at = ?,
				    club_name = c.name, club_street = c.street, club_postal_code = c.postal_code, club_city = c.city,
				    club_contact_email = c.contact_email, intro_text = c.invoice_intro, closing_text = c.invoice_closing,
				    account_id = ?, account_iban = ?, account_holder_name = ?, account_holder_street = ?,
				    account_holder_postal_code = ?, account_holder_city = ?, account_holder_country = ?,
				    delivery_status = CASE WHEN i.shipping = 'EMAIL' AND coalesce(i.recipient_email, '') <> ''
				                           THEN 'EMAIL_QUEUED' ELSE 'PRINT' END
				FROM club c WHERE c.id = i.club_id AND i.id = ? AND i.status = 'DRAFT'""")
			.params(number, reference, now(), account.id(), account.iban(), account.holderName(),
					account.holderStreet(), account.holderPostalCode(), account.holderCity(), account.holderCountry(),
					id)
			.update();
		if (updated != 1) {
			throw new IllegalStateException("Invoice " + id + " is not a draft");
		}
	}

	/** Queues the e-mail of an issued invoice if it goes by e-mail. */
	void deliver(UUID id) {
		Invoice inv = get(id);
		if (!"EMAIL_QUEUED".equals(inv.deliveryStatus())) {
			return;
		}
		queueMail(inv);
	}

	private void queueMail(Invoice inv) {
		String club = inv.snapshot().clubName();
		String body = """
				%s

				Im Anhang erhalten Sie die Rechnung Nr. %d "%s" über CHF %s, zahlbar bis %s.

				Die Rechnung enthält einen QR-Zahlteil, den Sie mit Ihrer Banking-App einlesen können.

				Freundliche Grüsse
				%s""".formatted(nz(inv.recipient().salutation()).isEmpty() ? "Guten Tag" : inv.recipient().salutation(),
				inv.number(), inv.title(), InvoicePdf.money(inv.total()), DATE.format(inv.dueDate()), club);
		outbox.queue(new OutgoingMail(TenantContext.require(), MAIL_KIND, inv.id(), inv.recipient().email(),
				inv.snapshot().clubContactEmail(), "Rechnung " + inv.number() + ": " + inv.title(), body));
	}

	/** Sends a failed (or printed) invoice again by e-mail, optionally to a corrected address. */
	public Invoice resend(UUID id, String email) {
		Invoice inv = get(id);
		if (!inv.issued()) {
			throw ApiException.conflict("error.invoice.notIssued");
		}
		String to = email == null || email.isBlank() ? inv.recipient().email() : email.trim();
		if (to == null || to.isBlank() || !to.contains("@")) {
			throw ApiException.validation("email", "error.invoice.email");
		}
		jdbc.sql("""
				UPDATE invoice SET recipient_email = ?, shipping = 'EMAIL', delivery_status = 'EMAIL_QUEUED',
				    delivery_error = NULL WHERE id = ?""").params(to, id).update();
		queueMail(get(id));
		return get(id);
	}

	/** Moves an invoice into the collective PDF for printing. */
	public Invoice toPrint(UUID id) {
		Invoice inv = get(id);
		if (!inv.issued()) {
			throw ApiException.conflict("error.invoice.notIssued");
		}
		jdbc.sql("UPDATE invoice SET delivery_status = 'PRINT' WHERE id = ?").param(id).update();
		return get(id);
	}

	/** Called by the outbox listener with the club set. */
	void deliveryFinished(UUID id, boolean sent, String error) {
		jdbc.sql("""
				UPDATE invoice SET delivery_status = ?, delivery_error = ?
				WHERE id = ? AND delivery_status = 'EMAIL_QUEUED'""")
			.params(sent ? "EMAIL_SENT" : "EMAIL_FAILED", sent ? null : error, id)
			.update();
	}

	// ---------------------------------------------------------------- cancel

	/** Cancels an issued invoice without payments; its number stays used. */
	public Invoice cancel(UUID id, String reason) {
		Invoice inv = get(id);
		if (reason == null || reason.isBlank()) {
			throw ApiException.validation("reason", "error.invoice.cancelReason");
		}
		if (!inv.issued()) {
			throw ApiException.conflict(Invoices.DRAFT.equals(inv.status()) ? "error.invoice.cancelDraft"
					: "error.invoice.alreadyCancelled");
		}
		if (inv.paid().signum() > 0) {
			throw ApiException.conflict("error.invoice.cancelPaid");
		}
		jdbc.sql("UPDATE invoice SET status = 'CANCELLED', cancelled_at = ?, cancel_reason = ? WHERE id = ?")
			.params(now(), reason.trim(), id)
			.update();
		audit.record(Audit.INVOICE_CANCELLED, "Rechnung " + inv.number(), Map.of("reason", reason.trim()));
		return get(id);
	}

	// ---------------------------------------------------------------- helpers

	LocalDate today() {
		return LocalDate.now(clock);
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

	private static int num(Object o) {
		return o == null ? 0 : ((Number) o).intValue();
	}

	private static String nz(String s) {
		return s == null ? "" : s.trim();
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
