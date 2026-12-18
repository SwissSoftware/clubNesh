package ch.clubnesh.common;

import java.math.BigInteger;
import java.util.Locale;

/** IBAN checks for Swiss and Liechtenstein accounts, the only ones a QR bill accepts. */
public final class Iban {

	private Iban() {
	}

	/** Electronic format: upper case, no blanks. */
	public static String normalize(String iban) {
		return iban == null ? "" : iban.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
	}

	/** Valid CH/LI IBAN (21 characters, ISO 13616 check digits). */
	public static boolean isValid(String iban) {
		String s = normalize(iban);
		if (!s.matches("^(CH|LI)[0-9]{2}[0-9A-Z]{17}$")) {
			return false;
		}
		return mod97(s) == 1;
	}

	/** QR-IBAN: institution ID (positions 5 to 9) between 30000 and 31999. */
	public static boolean isQrIban(String iban) {
		String s = normalize(iban);
		if (s.length() < 9) {
			return false;
		}
		int iid = Integer.parseInt(s.substring(4, 9));
		return iid >= 30000 && iid <= 31999;
	}

	static int mod97(String iban) {
		String rearranged = iban.substring(4) + iban.substring(0, 4);
		var digits = new StringBuilder();
		for (char c : rearranged.toCharArray()) {
			digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
		}
		return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue();
	}

}
