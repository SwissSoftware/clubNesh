package ch.clubnesh.fixtures;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Bank CSV, RaiseNow CSV and PayPal CSV in the structure of the providers' exports (design decision 9).
 * <p>
 * No real sample of these three formats is available yet (design, "Open Questions"). The headers below follow the
 * providers' documented German exports and are reconciled with anonymised real files in tasks 9.3 to 9.5; only the
 * column names may change then.
 */
public final class PaymentCsvFixtures {

	/** E-banking export: separator {@code ;}, dates {@code dd.MM.yyyy}, amounts with {@code '} as thousands separator. */
	public static final List<String> BANK_HEADER = List.of("Buchungsdatum", "Valuta", "Buchungstext", "Gutschrift",
			"Belastung", "Saldo");

	/** RaiseNow transaction export: separator {@code ,}, ISO dates, amounts with {@code .}. */
	public static final List<String> RAISENOW_HEADER = List.of("Transaction ID", "Created", "Status", "Amount",
			"Currency", "Payment Method", "First Name", "Last Name", "Email", "Phone", "Message");

	/** PayPal activity export (German): separator {@code ,}, dates {@code dd.MM.yyyy}, decimal comma. */
	public static final List<String> PAYPAL_HEADER = List.of("Datum", "Uhrzeit", "Zeitzone", "Name", "Typ", "Status",
			"Währung", "Brutto", "Gebühr", "Netto", "Absender E-Mail-Adresse", "Empfänger E-Mail-Adresse",
			"Transaktionscode", "Betreff", "Hinweis");

	private static final DateTimeFormatter CH_DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private PaymentCsvFixtures() {
	}

	/**
	 * Bank CSV with the given credits and one debit. QR references appear in the booking text; TWINT credits as
	 * "NACHNAME, VORNAME;+41…".
	 */
	public static String bankCsv(List<SyntheticCredit> credits) {
		var sb = new StringBuilder();
		semicolonLine(sb, BANK_HEADER);
		BigDecimal balance = new BigDecimal("12500.00");
		for (SyntheticCredit c : credits) {
			balance = balance.add(c.amount());
			String text;
			if (c.phone() != null) {
				text = "Gutschrift TWINT " + c.payerName() + ";" + c.phone();
			}
			else if (c.reference() != null) {
				text = "Gutschrift QR-Rechnung " + c.payerName() + " Referenz " + c.reference();
			}
			else {
				text = "Gutschrift " + c.payerName() + (c.message() == null ? "" : " " + c.message());
			}
			semicolonLine(sb, List.of(CH_DATE.format(c.bookingDate()), CH_DATE.format(c.bookingDate()), text,
					swiss(c.amount()), "", swiss(balance)));
		}
		semicolonLine(sb, List.of("28.02.2027", "28.02.2027", "Kontoführungsgebühr", "", "4.50", swiss(balance)));
		return sb.toString();
	}

	/** RaiseNow export with the given credits (all "succeeded", TWINT) and one failed attempt. */
	public static String raiseNowCsv(List<SyntheticCredit> credits) {
		var sb = new StringBuilder();
		commaLine(sb, RAISENOW_HEADER);
		for (SyntheticCredit c : credits) {
			String[] name = c.payerName().split(" ", 2);
			commaLine(sb, List.of(c.transactionId(), c.bookingDate() + "T10:15:00+01:00", "succeeded",
					c.amount().setScale(2).toPlainString(), "CHF", "twint", name[0], name.length > 1 ? name[1] : "",
					nullToEmpty(c.email()), nullToEmpty(c.phone()), nullToEmpty(c.message())));
		}
		commaLine(sb, List.of("rn-failed-1", "2027-02-03T11:00:00+01:00", "failed", "200.00", "CHF", "twint", "Test",
				"Abbruch", "", "", ""));
		return sb.toString();
	}

	/**
	 * PayPal export with the given credits as completed incoming payments in CHF, plus rows the import must skip: a
	 * pending payment, a payment in EUR and an outgoing transfer.
	 */
	public static String payPalCsv(List<SyntheticCredit> credits) {
		var sb = new StringBuilder();
		commaLine(sb, PAYPAL_HEADER);
		for (SyntheticCredit c : credits) {
			BigDecimal fee = c.fee() == null ? BigDecimal.ZERO : c.fee();
			commaLine(sb, List.of(CH_DATE.format(c.bookingDate()), "14:02:11", "Europe/Berlin", c.payerName(),
					"Zahlungseingang", "Abgeschlossen", "CHF", german(c.amount()), german(fee.negate()),
					german(c.amount().subtract(fee)), nullToEmpty(c.email()), "kasse@beispielverein.example.ch",
					c.transactionId(), nullToEmpty(c.message()), ""));
		}
		commaLine(sb, List.of("03.02.2027", "09:00:00", "Europe/Berlin", "Offen Person", "Zahlungseingang", "Ausstehend",
				"CHF", "100,00", "-3,20", "96,80", "offen@example.ch", "kasse@beispielverein.example.ch", "PP-PENDING",
				"", ""));
		commaLine(sb, List.of("04.02.2027", "09:00:00", "Europe/Berlin", "Euro Person", "Zahlungseingang",
				"Abgeschlossen", "EUR", "50,00", "-1,80", "48,20", "euro@example.ch", "kasse@beispielverein.example.ch",
				"PP-EUR", "", ""));
		commaLine(sb, List.of("05.02.2027", "09:00:00", "Europe/Berlin", "Beispielverein", "Allgemeine Abbuchung",
				"Abgeschlossen", "CHF", "-500,00", "0,00", "-500,00", "", "", "PP-WITHDRAW", "", ""));
		return sb.toString();
	}

	/** "1'600.00" */
	static String swiss(BigDecimal amount) {
		String plain = amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString();
		String[] parts = plain.split("\\.");
		String integer = parts[0].replaceAll("\\B(?=(\\d{3})+(?!\\d))", "'");
		return integer + "." + parts[1];
	}

	/** "1600,00" */
	static String german(BigDecimal amount) {
		return amount.setScale(2, RoundingMode.UNNECESSARY).toPlainString().replace('.', ',');
	}

	private static String nullToEmpty(String text) {
		return text == null ? "" : text;
	}

	private static void semicolonLine(StringBuilder sb, List<String> fields) {
		line(sb, fields, ';');
	}

	private static void commaLine(StringBuilder sb, List<String> fields) {
		line(sb, fields, ',');
	}

	private static void line(StringBuilder sb, List<String> fields, char separator) {
		for (int i = 0; i < fields.size(); i++) {
			if (i > 0) {
				sb.append(separator);
			}
			String f = fields.get(i);
			boolean quote = f.indexOf(separator) >= 0 || f.indexOf('"') >= 0 || f.indexOf(',') >= 0;
			sb.append(quote ? '"' + f.replace("\"", "\"\"") + '"' : f);
		}
		sb.append("\r\n");
	}

}
