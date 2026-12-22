package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import ch.clubnesh.common.ApiException;

/**
 * Reads the invoice export of another system (spec invoice-import, design decision 3). Only Clubdesk exists so far
 * ({@link ClubdeskInvoiceCsvParser}); the format is fixed, there is no column mapping.
 */
public interface InvoiceImportParser {

	/** Format name stored in the import log, e.g. {@code CLUBDESK}. */
	String format();

	/**
	 * Parses the file. Problems of the whole file (wrong type, missing columns, a member export) are thrown as
	 * {@link ApiException}; problems of single rows are in {@link Row#errors()}.
	 */
	Result parse(byte[] content);

	/** What the row becomes in ClubNesh. */
	enum Target {
		/** Issued, open or partly paid. */
		OPEN,
		/** Issued and fully paid in the other system. */
		PAID,
		/** Cancelled in the other system. */
		CANCELLED,
		/** Draft or unknown status: not imported. */
		SKIPPED
	}

	/** Recipient snapshot as written on the invoice. */
	record Recipient(String salutation, String name, String street, String addressExtra, String postalCode,
			String city, String country, String email, String shipping) {
	}

	/**
	 * One invoice row. Values that could not be read are {@code null}, with the reason in {@code errors}.
	 *
	 * @param sourceStatus status as written in the file, e.g. "Teilweise bezahlt"
	 * @param openAmount open amount after the rules of the spec (empty: 0 when paid, else the full amount)
	 * @param paidDate booking date of the takeover payment
	 * @param externalId ID of the recipient in the other system (Clubdesk {@code [Id]})
	 */
	record Row(int line, Long number, LocalDate invoiceDate, LocalDate dueDate, String title, BigDecimal amount,
			BigDecimal openAmount, String sourceStatus, Target target, int reminderLevel, String reference,
			String externalId, Recipient recipient, LocalDate paidDate, List<ApiException.Text> errors) {

		public boolean valid() {
			return errors.isEmpty();
		}

		/** Amount already paid in the other system. */
		public BigDecimal paid() {
			return amount == null || openAmount == null ? BigDecimal.ZERO : amount.subtract(openAmount);
		}

	}

	record Result(String charset, String separator, List<Row> rows) {
	}

}
