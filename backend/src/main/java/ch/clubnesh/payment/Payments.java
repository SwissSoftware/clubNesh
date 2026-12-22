package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Records of the payment API. */
public final class Payments {

	public static final String CAMT = "CAMT";
	public static final String BANK_CSV = "BANK_CSV";
	public static final String RAISENOW = "RAISENOW";
	public static final String PAYPAL = "PAYPAL";
	public static final String MANUAL = "MANUAL";
	/** Amount already paid in Clubdesk, taken over by the invoice import (change import-clubdesk-invoices). */
	public static final String CLUBDESK_IMPORT = "CLUBDESK_IMPORT";

	public static final String PAYMENT = "PAYMENT";
	public static final String COLLECTIVE_PAYOUT = "COLLECTIVE_PAYOUT";

	/** Why a payment is in the list "zu prüfen". */
	public enum ReviewReason {
		/** No reference, e.g. TWINT. */
		NO_REFERENCE,
		/** "Referenz unbekannt": no invoice in ClubNesh has this reference (neither own nor imported ones). */
		FOREIGN_REFERENCE,
		/** The invoice of the reference is cancelled. */
		CANCELLED_INVOICE,
		/** The invoice of the reference was already paid. */
		ALREADY_PAID,
		/** More than the open amount; the rest is not allocated. */
		OVERPAYMENT
	}

	private Payments() {
	}

	public record Allocation(UUID id, UUID invoiceId, Long invoiceNumber, String recipientName, String title,
			BigDecimal amount, boolean automatic) {
	}

	public record Payment(UUID id, UUID importId, UUID accountId, String accountLabel, String source, String method,
			String kind, LocalDate bookingDate, BigDecimal amount, BigDecimal fee, String reference, String payerName,
			String payerAddress, String phone, String email, String message, String externalId, BigDecimal allocated,
			BigDecimal remainder, ReviewReason reviewReason, String settledReason, OffsetDateTime settledAt,
			List<Allocation> allocations) {
	}

	public record ImportResult(UUID importId, String format, UUID accountId, int newCount, int duplicateCount,
			int assignedCount, int reviewCount, int payoutCount, String message) {
	}

	public record ImportLog(UUID id, String format, String fileName, UUID accountId, String accountLabel,
			String userEmail, int newCount, int duplicateCount, int assignedCount, int reviewCount, int payoutCount,
			OffsetDateTime createdAt, OffsetDateTime undoneAt) {
	}

	public record Suggestion(UUID invoiceId, Long number, String recipientName, String title, BigDecimal openAmount,
			double score, List<String> reasons) {
	}

	public record AllocationInput(UUID invoiceId, BigDecimal amount) {
	}

	public record ManualPayment(UUID invoiceId, LocalDate bookingDate, BigDecimal amount, UUID accountId,
			String remark) {
	}

	public record OpenItem(UUID invoiceId, UUID runId, String runTitle, Long number, String recipientName,
			String title, BigDecimal total, BigDecimal paid, BigDecimal openAmount, LocalDate dueDate,
			long daysOverdue, int reminderLevel, LocalDate lastReminderDate, String state) {
	}

	public record OpenItems(List<OpenItem> items, BigDecimal totalOpen, int count) {
	}

}
