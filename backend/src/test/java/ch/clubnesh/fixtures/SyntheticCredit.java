package ch.clubnesh.fixtures;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One incoming payment for the payment file fixtures (camt, bank CSV, RaiseNow, PayPal). Unused fields are
 * {@code null}.
 *
 * @param reference QR reference (27 digits) or creditor reference ("RF…")
 * @param payerName as the bank or provider writes it, e.g. "MUSTER, ANA" for TWINT
 * @param phone payer's phone in E.164, e.g. "+41791001001"
 * @param transactionId bank's or provider's unique ID ({@code AcctSvcrRef}, transaction code)
 */
public record SyntheticCredit(
		LocalDate bookingDate,
		BigDecimal amount,
		BigDecimal fee,
		String reference,
		String payerName,
		String payerStreet,
		String payerPostalCode,
		String payerCity,
		String phone,
		String email,
		String message,
		String transactionId) {

	/** A QR bill payment with reference, as it arrives in camt files. */
	public static SyntheticCredit qr(LocalDate date, String amount, String reference, String payerName,
			String transactionId) {
		return new SyntheticCredit(date, new BigDecimal(amount), null, reference, payerName, "Hauptstrasse 5", "4500",
				"Solothurn", null, null, null, transactionId);
	}

	/** A TWINT credit without reference: the bank text is "NACHNAME, VORNAME;+41…". */
	public static SyntheticCredit twint(LocalDate date, String amount, String lastName, String firstName, String phone,
			String transactionId) {
		return new SyntheticCredit(date, new BigDecimal(amount), null, null,
				lastName.toUpperCase() + ", " + firstName.toUpperCase(), null, null, null, phone, null, null,
				transactionId);
	}

	/** The collective payout of RaiseNow as it appears on the bank statement. */
	public static SyntheticCredit raiseNowPayout(LocalDate date, String amount, String transactionId) {
		return new SyntheticCredit(date, new BigDecimal(amount), null, null, "RaiseNow AG", "Hardturmstrasse 101",
				"8005", "Zürich", null, null, "RaiseNow Payout", transactionId);
	}

}
