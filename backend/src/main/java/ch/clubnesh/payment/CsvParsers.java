package ch.clubnesh.payment;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;

import ch.clubnesh.billing.PaymentReferences;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvReader;

/**
 * The three CSV formats (tasks 9.3 to 9.5): the e-banking CSV with a column mapping per account, and the fixed
 * profiles of RaiseNow and PayPal. Only credits are returned.
 */
public final class CsvParsers {

	private static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");

	/** 27 digits with valid check digit, also written in blocks ("21 00000 00003 …"). */
	private static final Pattern QR_REFERENCE = Pattern.compile("(?<![0-9])((?:\\d ?){26}\\d)(?![0-9])");

	private static final Pattern CREDITOR_REFERENCE = Pattern.compile("\\b(RF\\d{2}[0-9A-Z]{1,21})\\b");

	/** TWINT credit text: "NACHNAME, VORNAME;+41791001001". */
	private static final Pattern TWINT = Pattern.compile(
			"([\\p{Lu}'\\- ]+,[\\p{Lu}'\\- ]+);\\s*(\\+?[0-9][0-9 ]{7,})");

	/**
	 * Column mapping of a bank CSV. Columns are header names; either {@code amountColumn} (signed) or
	 * {@code creditColumn} (credits only) is set.
	 */
	public record Mapping(String dateColumn, String amountColumn, String creditColumn, String textColumn,
			String payerColumn, String referenceColumn, String dateFormat, String decimalSeparator,
			String thousandsSeparator) {

		Mapping normalized() {
			return new Mapping(dateColumn, blank(amountColumn), blank(creditColumn), blank(textColumn),
					blank(payerColumn), blank(referenceColumn), dateFormat == null ? "dd.MM.yyyy" : dateFormat,
					decimalSeparator == null || decimalSeparator.isEmpty() ? "." : decimalSeparator,
					thousandsSeparator == null ? "'" : thousandsSeparator);
		}

	}

	public record Preview(List<String> header, List<List<String>> sample, Mapping mapping, List<ParsedCredit> credits) {
	}

	private CsvParsers() {
	}

	/** A mapping guessed from the column names of the header, for the first import. */
	public static Mapping guess(List<String> header) {
		String date = find(header, "buchungsdatum", "buchung", "datum", "date");
		String credit = find(header, "gutschrift", "haben", "credit");
		String amount = credit == null ? find(header, "betrag", "amount") : null;
		String text = find(header, "buchungstext", "text", "beschreibung", "mitteilung", "details");
		String payer = find(header, "auftraggeber", "zahlungspflichtiger", "absender");
		String reference = find(header, "referenz", "reference");
		return new Mapping(date, amount, credit, text, payer, reference, "dd.MM.yyyy", ".", "'");
	}

	public static List<String> header(byte[] content) {
		return CsvReader.read(content).header();
	}

	public static Preview preview(byte[] content, Mapping mapping) {
		CsvReader.Result csv = CsvReader.read(content);
		Mapping m = mapping == null ? guess(csv.header()) : mapping;
		List<List<String>> sample = csv.rows().stream().limit(5).map(CsvReader.Row::fields).toList();
		List<ParsedCredit> credits;
		try {
			credits = bank(content, m);
		}
		catch (ApiException e) {
			credits = List.of();
		}
		return new Preview(csv.header(), sample, m, credits);
	}

	public static List<ParsedCredit> bank(byte[] content, Mapping mapping) {
		CsvReader.Result csv = CsvReader.read(content);
		Mapping m = mapping.normalized();
		int date = column(csv.header(), m.dateColumn(), "dateColumn");
		int amount = m.amountColumn() == null ? -1 : column(csv.header(), m.amountColumn(), "amountColumn");
		int credit = m.creditColumn() == null ? -1 : column(csv.header(), m.creditColumn(), "creditColumn");
		if (amount < 0 && credit < 0) {
			throw ApiException.validation("creditColumn", "error.payment.mapping.amount");
		}
		int text = m.textColumn() == null ? -1 : column(csv.header(), m.textColumn(), "textColumn");
		int payer = m.payerColumn() == null ? -1 : column(csv.header(), m.payerColumn(), "payerColumn");
		int reference = m.referenceColumn() == null ? -1 : column(csv.header(), m.referenceColumn(), "referenceColumn");
		DateTimeFormatter format;
		try {
			format = DateTimeFormatter.ofPattern(m.dateFormat());
		}
		catch (IllegalArgumentException e) {
			throw ApiException.validation("dateFormat", "error.payment.mapping.dateFormat");
		}
		var credits = new ArrayList<ParsedCredit>();
		for (CsvReader.Row row : csv.rows()) {
			String raw = (credit >= 0 ? row.get(credit) : row.get(amount)).trim();
			if (raw.isEmpty()) {
				continue;
			}
			BigDecimal value = number(raw, m.decimalSeparator(), m.thousandsSeparator(), row.line());
			if (value.signum() <= 0) {
				continue;
			}
			LocalDate day;
			try {
				day = LocalDate.parse(row.get(date).trim(), format);
			}
			catch (DateTimeParseException e) {
				throw rowError(row.line(), "error.payment.csv.date", row.get(date));
			}
			String t = blank(text < 0 ? null : row.get(text));
			String name = blank(payer < 0 ? null : row.get(payer));
			String phone = null;
			String method = "bank";
			if (t != null) {
				Matcher tw = TWINT.matcher(t);
				if (tw.find()) {
					name = name == null ? tw.group(1).trim().replaceFirst("^TWINT\\s+", "") : name;
					phone = tw.group(2).replace(" ", "");
					method = "twint";
				}
			}
			String ref = blank(reference < 0 ? null : row.get(reference));
			ref = ref == null ? reference(t) : ref.replace(" ", "");
			credits.add(new ParsedCredit(null, day, value, null, ref, name, null, phone, null, t, method, null));
		}
		return credits;
	}

	/** RaiseNow transaction export: only "succeeded" transactions. */
	public static List<ParsedCredit> raiseNow(byte[] content) {
		CsvReader.Result csv = CsvReader.read(content);
		Map<String, Integer> c = columns(csv.header(), "Transaction ID", "Created", "Status", "Amount", "Currency",
				"Payment Method", "First Name", "Last Name", "Email", "Phone", "Message");
		var credits = new ArrayList<ParsedCredit>();
		for (CsvReader.Row row : csv.rows()) {
			if (!"succeeded".equalsIgnoreCase(row.get(c.get("Status")).trim())
					|| !"CHF".equalsIgnoreCase(row.get(c.get("Currency")).trim())) {
				continue;
			}
			BigDecimal amount = number(row.get(c.get("Amount")), ".", "'", row.line());
			if (amount.signum() <= 0) {
				continue;
			}
			LocalDate day;
			try {
				day = OffsetDateTime.parse(row.get(c.get("Created")).trim()).atZoneSameInstant(ZURICH).toLocalDate();
			}
			catch (DateTimeParseException e) {
				throw rowError(row.line(), "error.payment.csv.date", row.get(c.get("Created")));
			}
			String name = (row.get(c.get("First Name")).trim() + " " + row.get(c.get("Last Name")).trim()).trim();
			String method = blank(row.get(c.get("Payment Method")));
			credits.add(new ParsedCredit(null, day, amount, null, null, blank(name), null,
					blank(row.get(c.get("Phone"))), blank(row.get(c.get("Email"))), blank(row.get(c.get("Message"))),
					method == null ? "raisenow" : method.toLowerCase(Locale.ROOT),
					blank(row.get(c.get("Transaction ID")))));
		}
		return credits;
	}

	/** PayPal activity export: only completed incoming payments in CHF; gross amount and fee separately. */
	public static List<ParsedCredit> payPal(byte[] content) {
		CsvReader.Result csv = CsvReader.read(content);
		Map<String, Integer> c = columns(csv.header(), "Datum", "Name", "Status", "Währung", "Brutto", "Gebühr",
				"Absender E-Mail-Adresse", "Transaktionscode", "Betreff", "Hinweis");
		var format = DateTimeFormatter.ofPattern("dd.MM.yyyy");
		var credits = new ArrayList<ParsedCredit>();
		for (CsvReader.Row row : csv.rows()) {
			if (!"Abgeschlossen".equalsIgnoreCase(row.get(c.get("Status")).trim())
					|| !"CHF".equalsIgnoreCase(row.get(c.get("Währung")).trim())) {
				continue;
			}
			BigDecimal gross = number(row.get(c.get("Brutto")), ",", ".", row.line());
			if (gross.signum() <= 0) {
				continue;
			}
			String feeText = row.get(c.get("Gebühr")).trim();
			BigDecimal fee = feeText.isEmpty() ? null : number(feeText, ",", ".", row.line()).abs();
			LocalDate day;
			try {
				day = LocalDate.parse(row.get(c.get("Datum")).trim(), format);
			}
			catch (DateTimeParseException e) {
				throw rowError(row.line(), "error.payment.csv.date", row.get(c.get("Datum")));
			}
			String subject = blank(row.get(c.get("Betreff")));
			String note = blank(row.get(c.get("Hinweis")));
			String message = subject == null ? note : note == null ? subject : subject + " " + note;
			credits.add(new ParsedCredit(null, day, gross, fee == null || fee.signum() == 0 ? null : fee,
					reference(message), blank(row.get(c.get("Name"))), null, null,
					blank(row.get(c.get("Absender E-Mail-Adresse"))), message, "paypal",
					blank(row.get(c.get("Transaktionscode")))));
		}
		return credits;
	}

	/** A QR reference (27 digits, valid check digit) or creditor reference in a free text. */
	static String reference(String text) {
		if (text == null) {
			return null;
		}
		Matcher qr = QR_REFERENCE.matcher(text);
		while (qr.find()) {
			String digits = qr.group(1).replace(" ", "");
			if (PaymentReferences.isValidQrReference(digits)) {
				return digits;
			}
		}
		Matcher rf = CREDITOR_REFERENCE.matcher(text.toUpperCase(Locale.ROOT));
		while (rf.find()) {
			if (PaymentReferences.isValidCreditorReference(rf.group(1))) {
				return rf.group(1);
			}
		}
		return null;
	}

	/** "1'600.00", "1600,00", "-500,00", "CHF 80.00" */
	static BigDecimal number(String text, String decimal, String thousands, int line) {
		String t = text.trim().replace("CHF", "").replace(" ", "").replace("\u00a0", "");
		if (thousands != null && !thousands.isEmpty()) {
			t = t.replace(thousands, "");
		}
		t = t.replace("’", "");
		if (!".".equals(decimal)) {
			t = t.replace(decimal, ".");
		}
		try {
			return new BigDecimal(t).setScale(2, java.math.RoundingMode.HALF_UP);
		}
		catch (NumberFormatException | ArithmeticException e) {
			throw rowError(line, "error.payment.csv.amount", text);
		}
	}

	private static Map<String, Integer> columns(List<String> header, String... names) {
		var map = new java.util.HashMap<String, Integer>();
		for (String n : names) {
			int i = indexOf(header, n);
			if (i < 0) {
				throw ApiException.of(HttpStatus.BAD_REQUEST, "error.payment.csv.column", n);
			}
			map.put(n, i);
		}
		return map;
	}

	private static int column(List<String> header, String name, String field) {
		int i = name == null ? -1 : indexOf(header, name);
		if (i < 0) {
			throw ApiException.validation(field, "error.payment.mapping.column", name == null ? "" : name);
		}
		return i;
	}

	private static int indexOf(List<String> header, String name) {
		for (int i = 0; i < header.size(); i++) {
			if (header.get(i).trim().equalsIgnoreCase(name.trim())) {
				return i;
			}
		}
		return -1;
	}

	private static String find(List<String> header, String... candidates) {
		for (String c : candidates) {
			for (String h : header) {
				if (h.trim().toLowerCase(Locale.ROOT).equals(c)) {
					return h;
				}
			}
		}
		for (String c : candidates) {
			for (String h : header) {
				if (h.trim().toLowerCase(Locale.ROOT).contains(c)) {
					return h;
				}
			}
		}
		return null;
	}

	private static ApiException rowError(int line, String key, String value) {
		return ApiException.of(HttpStatus.BAD_REQUEST, key, line, value);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
