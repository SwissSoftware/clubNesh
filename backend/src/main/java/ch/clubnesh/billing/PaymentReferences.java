package ch.clubnesh.billing;

import java.math.BigInteger;
import java.util.Locale;

/**
 * Payment references of ClubNesh invoices (design decision 7).
 * <ul>
 * <li>QR reference (QR-IBAN): prefix of the account (bank customer ID), ClubNesh marker {@code 7}, invoice number with
 * leading zeros, check digit modulo 10 recursive: 27 digits. The marker separates ClubNesh references from Clubdesk
 * references with the same prefix.</li>
 * <li>Creditor reference ISO 11649 (normal IBAN): {@code RF}, check digits modulo 97, invoice number.</li>
 * </ul>
 */
public final class PaymentReferences {

	/** Marks references created by ClubNesh. */
	public static final char CLUBNESH_MARKER = '7';

	private static final int[] MOD10_TABLE = { 0, 9, 4, 6, 8, 2, 7, 1, 3, 5 };

	private PaymentReferences() {
	}

	public static String qrReference(String prefix, long invoiceNumber) {
		String p = prefix == null ? "" : prefix;
		if (!p.matches("[0-9]*")) {
			throw new IllegalArgumentException("Prefix must be digits only");
		}
		int numberDigits = 26 - p.length() - 1;
		String number = Long.toString(invoiceNumber);
		if (invoiceNumber <= 0 || number.length() > numberDigits) {
			throw new IllegalArgumentException("Invoice number " + invoiceNumber + " does not fit after prefix " + p);
		}
		String body = p + CLUBNESH_MARKER + "0".repeat(numberDigits - number.length()) + number;
		return body + mod10Recursive(body);
	}

	/** Check digit of a QR reference body (26 digits), Swiss "Modulo 10 rekursiv". */
	public static int mod10Recursive(String digits) {
		int carry = 0;
		for (int i = 0; i < digits.length(); i++) {
			char c = digits.charAt(i);
			if (c < '0' || c > '9') {
				throw new IllegalArgumentException("Digits only");
			}
			carry = MOD10_TABLE[(carry + c - '0') % 10];
		}
		return (10 - carry) % 10;
	}

	/** Whether {@code reference} is a 27-digit QR reference with a correct check digit. */
	public static boolean isValidQrReference(String reference) {
		String r = reference == null ? "" : reference.replace(" ", "");
		return r.matches("[0-9]{27}") && mod10Recursive(r.substring(0, 26)) == r.charAt(26) - '0';
	}

	/** Whether a valid QR reference was created by ClubNesh with this prefix. */
	public static boolean isClubNeshReference(String reference, String prefix) {
		String p = prefix == null ? "" : prefix;
		return isValidQrReference(reference) && reference.startsWith(p)
				&& reference.charAt(p.length()) == CLUBNESH_MARKER;
	}

	/** ISO 11649 creditor reference, e.g. {@code RF18000000000000000001100} → compact {@code RF..1100}. */
	public static String creditorReference(long invoiceNumber) {
		String body = Long.toString(invoiceNumber);
		int check = 98 - mod97(body + "RF00");
		return "RF" + (check < 10 ? "0" : "") + check + body;
	}

	public static boolean isValidCreditorReference(String reference) {
		String r = reference == null ? "" : reference.replace(" ", "").toUpperCase(Locale.ROOT);
		return r.matches("RF[0-9]{2}[0-9A-Z]{1,21}") && mod97(r.substring(4) + r.substring(0, 4)) == 1;
	}

	private static int mod97(String text) {
		var digits = new StringBuilder();
		for (char c : text.toCharArray()) {
			digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
		}
		return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue();
	}

}
