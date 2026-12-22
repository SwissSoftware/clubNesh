package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvReader;

/**
 * The Clubdesk invoice export (spec invoice-import, "Clubdesk-Rechnungsexport einlesen", design decision 3): 58
 * columns, resolved by name from the header. {@code Status} occurs twice; the first one is the invoice status. Encoding
 * and separator are detected by {@link CsvReader}, as for the member import.
 */
@Component
public class ClubdeskInvoiceCsvParser implements InvoiceImportParser {

	public static final String FORMAT = "CLUBDESK";

	static final String NUMBER = "Nummer";
	static final String INVOICE_DATE = "Rechnungsdatum";
	static final String RECIPIENT = "Empfänger";
	static final String SUBJECT = "Betreff";
	static final String AMOUNT = "Betrag";
	static final String STATUS = "Status";
	static final String DUNNING = "Mahnstatus";
	static final String DUE_DATE = "Fällig am";
	static final String LAST_NAME = "Nachname";
	static final String FIRST_NAME = "Vorname";
	static final String COMPANY = "Firma";
	static final String STREET = "Adresse";
	static final String ADDRESS_EXTRA = "Adress-Zusatz";
	static final String POSTAL_CODE = "PLZ";
	static final String CITY = "Ort";
	static final String COUNTRY = "Land";
	static final String EMAIL = "E-Mail";
	static final String SALUTATION = "Anrede";
	static final String OPEN_AMOUNT = "Offener Betrag";
	static final String REFERENCE = "Referenznummer";
	static final String SHIPPING = "Versandart";
	static final String CHANGED_AT = "Geändert am";
	static final String ID = "[Id]";

	/** Without these columns the file is not an invoice export. */
	static final List<String> REQUIRED = List.of(NUMBER, INVOICE_DATE, DUE_DATE, SUBJECT, AMOUNT, STATUS,
			OPEN_AMOUNT, REFERENCE);

	/** Column only in the member export. */
	static final String MEMBER_EXPORT_COLUMN = "[Gruppen]";

	/**
	 * Clubdesk status (lower case) → ClubNesh. Only "Gestellt" and "Teilweise bezahlt" are confirmed by a real export;
	 * the others are assumed (design, Open Questions). Everything else is skipped and shown in the preview.
	 */
	static final Map<String, Target> STATUS_MAP = Map.of("gestellt", Target.OPEN, "teilweise bezahlt", Target.OPEN,
			"bezahlt", Target.PAID, "storniert", Target.CANCELLED);

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu")
		.withResolverStyle(ResolverStyle.STRICT);

	@Override
	public String format() {
		return FORMAT;
	}

	@Override
	public Result parse(byte[] content) {
		if (content == null || content.length == 0) {
			throw ApiException.validation("file", "error.import.empty");
		}
		if (binary(content)) {
			throw ApiException.validation("file", "error.invoiceImport.fileType");
		}
		CsvReader.Result csv = CsvReader.read(content);
		Map<String, Integer> index = index(csv.header());
		List<String> missing = REQUIRED.stream().filter(c -> !index.containsKey(c)).toList();
		if (!missing.isEmpty()) {
			if (index.containsKey(MEMBER_EXPORT_COLUMN)) {
				throw ApiException.validation("file", "error.invoiceImport.memberExport");
			}
			throw ApiException.validation("file", "error.invoiceImport.missingColumns", String.join(", ", missing))
				.with("missingColumns", missing);
		}
		var rows = new ArrayList<Row>();
		for (CsvReader.Row r : csv.rows()) {
			rows.add(row(r, index));
		}
		return new Result(csv.charset().name(), String.valueOf(csv.separator()), rows);
	}

	/** Column name → index of its first occurrence, so the first {@code Status} is the invoice status. */
	static Map<String, Integer> index(List<String> header) {
		var index = new HashMap<String, Integer>();
		for (int i = 0; i < header.size(); i++) {
			index.putIfAbsent(header.get(i).trim(), i);
		}
		return index;
	}

	private Row row(CsvReader.Row r, Map<String, Integer> index) {
		var errors = new ArrayList<ApiException.Text>();
		String status = value(r, index, STATUS);
		Target target = STATUS_MAP.getOrDefault(status.toLowerCase(Locale.ROOT), Target.SKIPPED);

		Long number = null;
		String numberText = value(r, index, NUMBER);
		if (numberText.matches("[0-9]{1,15}") && Long.parseLong(numberText) > 0) {
			number = Long.parseLong(numberText);
		}
		else {
			errors.add(new ApiException.Text("error.invoiceImport.number"));
		}
		LocalDate invoiceDate = date(value(r, index, INVOICE_DATE));
		if (invoiceDate == null) {
			errors.add(new ApiException.Text("error.invoiceImport.invoiceDate"));
		}
		LocalDate dueDate = date(value(r, index, DUE_DATE));
		if (dueDate == null) {
			errors.add(new ApiException.Text("error.invoiceImport.dueDate"));
		}
		else if (invoiceDate != null && dueDate.isBefore(invoiceDate)) {
			errors.add(new ApiException.Text("error.invoiceImport.dueBeforeInvoice"));
		}
		String title = value(r, index, SUBJECT);
		if (title.isEmpty()) {
			errors.add(new ApiException.Text("error.invoiceImport.subject"));
		}
		BigDecimal amount = amount(value(r, index, AMOUNT));
		if (amount == null || amount.signum() <= 0) {
			errors.add(new ApiException.Text("error.invoiceImport.amount"));
			amount = null;
		}
		BigDecimal open = openAmount(value(r, index, OPEN_AMOUNT), target, amount);
		if (open == null && amount != null) {
			errors.add(new ApiException.Text("error.invoiceImport.openAmount"));
		}
		else if (open != null && amount != null && (open.signum() < 0 || open.compareTo(amount) > 0)) {
			errors.add(new ApiException.Text("error.invoiceImport.openAmount"));
			open = null;
		}
		String reference = normalizeReference(value(r, index, REFERENCE));
		String referenceError = checkReference(reference);
		if (referenceError != null) {
			errors.add(new ApiException.Text(referenceError));
		}
		Recipient recipient = recipient(r, index);
		if (recipient.name().isEmpty()) {
			errors.add(new ApiException.Text("error.invoiceImport.recipient"));
		}
		LocalDate changed = date(firstWord(value(r, index, CHANGED_AT)));
		String externalId = value(r, index, ID);
		// A skipped row is reported with its status only; its other values do not matter.
		List<ApiException.Text> rowErrors = target == Target.SKIPPED ? List.of() : List.copyOf(errors);
		return new Row(r.line(), number, invoiceDate, dueDate, title, amount, open, status, target,
				reminderLevel(value(r, index, DUNNING)), reference.isEmpty() ? null : reference,
				externalId.isEmpty() ? null : externalId, recipient, changed != null ? changed : invoiceDate,
				rowErrors);
	}

	/**
	 * Recipient snapshot: company, or else "Nachname Vorname", or else the column {@code Empfänger}. The postal code
	 * is trimmed (the real export has one with a trailing blank).
	 */
	private static Recipient recipient(CsvReader.Row r, Map<String, Integer> index) {
		String company = value(r, index, COMPANY);
		String person = (value(r, index, LAST_NAME) + " " + value(r, index, FIRST_NAME)).trim();
		String name = !company.isEmpty() ? company : !person.isEmpty() ? person : value(r, index, RECIPIENT);
		String email = value(r, index, EMAIL);
		String shipping = "E-Mail".equalsIgnoreCase(value(r, index, SHIPPING)) ? "EMAIL" : "POST";
		return new Recipient(blank(value(r, index, SALUTATION)), name, blank(value(r, index, STREET)),
				blank(value(r, index, ADDRESS_EXTRA)), blank(value(r, index, POSTAL_CODE)), blank(value(r, index, CITY)),
				blank(value(r, index, COUNTRY)), blank(email), shipping);
	}

	/**
	 * {@code Mahnstatus}: empty → 0. Otherwise the first digit 1 or 2 is the level, and any other text counts as level
	 * 1 (the exact Clubdesk wording is still open, design decision 1).
	 */
	static int reminderLevel(String dunning) {
		if (dunning == null || dunning.isBlank()) {
			return 0;
		}
		for (char c : dunning.toCharArray()) {
			if (c == '1' || c == '2') {
				return c - '0';
			}
			if (Character.isDigit(c)) {
				break;
			}
		}
		return 1;
	}

	/** Empty open amount: 0 for a paid invoice, else the full amount. A paid invoice is always fully paid. */
	private static BigDecimal openAmount(String text, Target target, BigDecimal amount) {
		if (target == Target.PAID) {
			return amount == null ? null : BigDecimal.ZERO.setScale(2);
		}
		if (text.isEmpty()) {
			return amount;
		}
		return amount(text);
	}

	/** {@code 1'600.00}, {@code 85.00}, {@code 85}; also with a typographic apostrophe or blanks as separators. */
	static BigDecimal amount(String text) {
		String t = text.replace("'", "").replace("’", "").replace(" ", "").replace("\u00a0", "");
		if (!t.matches("-?[0-9]+(\\.[0-9]{1,2})?")) {
			return null;
		}
		return new BigDecimal(t).setScale(2);
	}

	static LocalDate date(String text) {
		try {
			return text.isEmpty() ? null : LocalDate.parse(text, DATE);
		}
		catch (DateTimeParseException e) {
			return null;
		}
	}

	static String normalizeReference(String reference) {
		return reference.replace(" ", "").toUpperCase(Locale.ROOT);
	}

	/**
	 * Checks a payment reference (task 3.3): a QR reference has 27 digits and a correct check digit (modulo 10
	 * recursive), a creditor reference ISO 11649 starts with {@code RF} and has correct check digits (modulo 97).
	 *
	 * @return the message key of the problem, or {@code null} if the reference is valid
	 */
	static String checkReference(String reference) {
		if (reference.isEmpty()) {
			return "error.invoiceImport.referenceMissing";
		}
		if (reference.matches("[0-9]+")) {
			if (reference.length() != 27) {
				return "error.invoiceImport.referenceFormat";
			}
			return PaymentReferences.isValidQrReference(reference) ? null : "error.invoiceImport.referenceCheckDigit";
		}
		if (reference.startsWith("RF")) {
			return PaymentReferences.isValidCreditorReference(reference) ? null
					: "error.invoiceImport.referenceCheckDigit";
		}
		return "error.invoiceImport.referenceFormat";
	}

	/** Whether the reference is a QR reference, which needs an account with QR-IBAN. */
	static boolean isQrReference(String reference) {
		return reference != null && reference.matches("[0-9]{27}");
	}

	/** A PDF, ZIP/Excel or other binary file instead of CSV. */
	private static boolean binary(byte[] content) {
		if (content.length >= 4 && content[0] == '%' && content[1] == 'P' && content[2] == 'D' && content[3] == 'F') {
			return true;
		}
		if (content.length >= 2 && content[0] == 'P' && content[1] == 'K') {
			return true;
		}
		for (int i = 0; i < Math.min(content.length, 4096); i++) {
			if (content[i] == 0) {
				return true;
			}
		}
		return false;
	}

	private static String value(CsvReader.Row r, Map<String, Integer> index, String column) {
		Integer i = index.get(column);
		return i == null ? "" : r.get(i).trim();
	}

	private static String firstWord(String text) {
		int blank = text.indexOf(' ');
		return blank < 0 ? text : text.substring(0, blank);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
