package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Records of the invoice API (spec membership-billing). */
public final class Invoices {

	private Invoices() {
	}

	public static final String DRAFT = "DRAFT";
	public static final String ISSUED = "ISSUED";
	public static final String CANCELLED = "CANCELLED";

	/** Where an invoice comes from (change import-clubdesk-invoices). */
	public static final String SOURCE_CLUBNESH = "CLUBNESH";
	public static final String SOURCE_CLUBDESK = "CLUBDESK";

	/** Shown state: DRAFT, OPEN, PARTIAL, PAID, OVERDUE (open or partial after the due date), CANCELLED. */
	public enum State {
		DRAFT, OPEN, PARTIAL, PAID, OVERDUE, CANCELLED
	}

	public record Line(int position, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount,
			String kind) {
	}

	public record LineInput(String description, BigDecimal quantity, BigDecimal unitPrice) {
	}

	public record Recipient(String kind, UUID memberId, UUID householdId, String salutation, String name,
			String attention, String street, String addressExtra, String postalCode, String city, String country,
			String email, String shipping) {
	}

	public record Snapshot(String clubName, String clubStreet, String clubPostalCode, String clubCity,
			String clubContactEmail, String introText, String closingText, UUID accountId, String accountIban,
			String accountHolderName, String accountHolderStreet, String accountHolderPostalCode,
			String accountHolderCity, String accountHolderCountry) {
	}

	/**
	 * An invoice with lines and payment state. {@code source} is CLUBNESH or CLUBDESK (imported); {@code noMember} marks
	 * an imported invoice whose Clubdesk ID ({@code externalId}) matched no member.
	 */
	public record Invoice(UUID id, UUID runId, String status, State state, Long number, String reference, String title,
			LocalDate invoiceDate, LocalDate dueDate, Recipient recipient, Snapshot snapshot, List<Line> lines,
			List<UUID> memberIds, BigDecimal total, BigDecimal paid, BigDecimal openAmount, LocalDate lastPaymentDate,
			String deliveryStatus, String deliveryError, OffsetDateTime issuedAt, OffsetDateTime cancelledAt,
			String cancelReason, int reminderLevel, LocalDate expectedSendDate, String source, UUID importId,
			String externalId, boolean noMember) {

		public boolean issued() {
			return ISSUED.equals(status);
		}

		public boolean imported() {
			return SOURCE_CLUBDESK.equals(source);
		}

	}

	/**
	 * A row of the invoice overview; {@code source} and {@code noMember} as in {@link Invoice}. {@code expectedSendDate} is set while the mail waits for a later day of the mail
	 * quota (spec mail-delivery).
	 */
	public record Row(UUID id, UUID runId, String runTitle, Long number, String recipientName, String title,
			BigDecimal total, BigDecimal paid, BigDecimal openAmount, LocalDate dueDate, String status, State state,
			String deliveryStatus, int reminderLevel, LocalDate expectedSendDate, String source, boolean noMember) {

		Row withExpectedSendDate(LocalDate date) {
			return new Row(id, runId, runTitle, number, recipientName, title, total, paid, openAmount, dueDate, status,
					state, deliveryStatus, reminderLevel, date, source, noMember);
		}

	}

	/** Changes to a draft. Null fields stay as they are; {@code lines} replaces all lines. */
	public record DraftInput(String title, LocalDate invoiceDate, LocalDate dueDate, List<LineInput> lines,
			String recipientName, String recipientAttention, String recipientStreet, String recipientPostalCode,
			String recipientCity, String recipientEmail, String shipping) {
	}

	/** A single invoice outside a run, to a member (also a company) or a household. */
	public record SingleInput(UUID memberId, UUID householdId, String title, LocalDate invoiceDate, LocalDate dueDate,
			List<LineInput> lines) {
	}

	public record RunInput(String title, LocalDate referenceDate, LocalDate invoiceDate, LocalDate dueDate,
			List<UUID> groupIds) {
	}

	public record Run(UUID id, String title, LocalDate referenceDate, LocalDate invoiceDate, LocalDate dueDate,
			List<UUID> groupIds, String status, int issueTotal, int issueDone, String issueError, int drafts,
			int issued, int emails, int print, int failed, BigDecimal total, OffsetDateTime createdAt,
			OffsetDateTime issuedAt, int draftEmails, int draftPrint) {
	}

	/**
	 * Result of creating a run: the run, how many members were skipped, the cases to check and how many drafts go by
	 * e-mail without an address (they will be printed).
	 */
	public record RunCreated(Run run, int created, int skippedMembers, List<FeeService.PreviewReview> reviews,
			int missingEmail) {
	}

}
