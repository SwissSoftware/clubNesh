package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One incoming payment read from a file (design decision 9). Unknown fields are {@code null}.
 *
 * @param iban account from the file (camt) or {@code null} when the account is chosen in the import
 * @param method e.g. {@code twint}, {@code paypal}, {@code bank}
 * @param externalId transaction ID of the bank or provider, {@code null} if the file has none
 */
public record ParsedCredit(String iban, LocalDate bookingDate, BigDecimal amount, BigDecimal fee, String reference,
		String payerName, String payerAddress, String phone, String email, String message, String method,
		String externalId) {

	/** Gutschriften von RaiseNow auf dem Kontoauszug sind Sammelauszahlungen (design decision 9). */
	public boolean collectivePayout() {
		return contains(payerName, "raisenow") || contains(message, "raisenow");
	}

	private static boolean contains(String text, String part) {
		return text != null && text.toLowerCase(java.util.Locale.ROOT).contains(part);
	}

}
