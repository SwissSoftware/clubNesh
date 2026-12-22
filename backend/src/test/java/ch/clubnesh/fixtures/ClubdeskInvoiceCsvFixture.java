package ch.clubnesh.fixtures;

import java.util.ArrayList;
import java.util.List;

/**
 * Writes synthetic invoices as a Clubdesk invoice export (change import-clubdesk-invoices, design decision 8): UTF-8
 * without BOM, separator {@code ,}, every field in double quotes, LF line ends, the 58 columns below with the column
 * {@code Status} twice (invoice status, then member status). All names, addresses and IDs are invented; the
 * references are valid QR references with the test prefix {@link #PREFIX}, but without the ClubNesh marker.
 */
public final class ClubdeskInvoiceCsvFixture {

	/** The 58 column headers of the Clubdesk invoice export, in order. */
	public static final List<String> HEADER = List.of("Nummer", "Rechnungsdatum", "Empfänger", "Betreff", "Betrag",
			"Status", "Mahnstatus", "Fällig am", "Nachname", "Vorname", "Firma", "Geburtsdatum", "Jahrgang", "Adresse",
			"Adress-Zusatz", "PLZ", "Ort", "Land", "Telefon Privat", "Telefon Geschäft", "Telefon Mobil", "Fax",
			"E-Mail", "E-Mail Alternativ", "Status", "Eintritt", "Geschlecht", "Zivilstand", "Nationalität", "Anrede",
			"Briefanrede", "Benutzer-Id", "Austritt", "Firmen-Webseite", "Nie mahnen", "IBAN", "BIC", "Kontoinhaber",
			"SEPA-Lastschrift erlauben", "Mandatsreferenz", "Mandat Unterschriftsdatum", "Lastschriftart",
			"Letzter Lastschrifteinzug", "Titel", "IBAN (maskiert)", "Abgeschlossen am", "Kommunikationsart",
			"[Letzte Änderung]", "[Geändert durch]", "Offener Betrag", "Überbezahlt Betrag", "Abgeschrieben Betrag",
			"Zahlungsart", "Referenznummer", "Versandart", "Erstellt am", "Geändert am", "[Id]");

	/** Bank prefix of the test club's QR references, the same as the account of {@code BillingTest}. */
	public static final String PREFIX = "210000";

	private static final String EDITOR = "Verwaltung Beispielverein";
	private static final int[] MOD10 = { 0, 9, 4, 6, 8, 2, 7, 1, 3, 5 };

	/**
	 * One invoice row. All values are text as in the file, so tests can write invalid values too.
	 *
	 * @param id value of {@code [Id]}, the Clubdesk ID of the recipient
	 * @param memberStatus second {@code Status} column, e.g. "Aktivmitglied" or "Ehemaliges Mitglied"
	 */
	public record Invoice(String number, String invoiceDate, String subject, String amount, String status,
			String dunning, String dueDate, String lastName, String firstName, String company, String street,
			String postalCode, String city, String country, String email, String salutation, String memberStatus,
			String openAmount, String reference, String shipping, String changedAt, String id) {

		public Invoice withNumber(String v) {
			return new Invoice(v, invoiceDate, subject, amount, status, dunning, dueDate, lastName, firstName, company,
					street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withAmounts(String total, String open) {
			return new Invoice(number, invoiceDate, subject, total, status, dunning, dueDate, lastName, firstName,
					company, street, postalCode, city, country, email, salutation, memberStatus, open, reference,
					shipping, changedAt, id);
		}

		public Invoice withStatus(String v) {
			return new Invoice(number, invoiceDate, subject, amount, v, dunning, dueDate, lastName, firstName, company,
					street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withDunning(String v) {
			return new Invoice(number, invoiceDate, subject, amount, status, v, dueDate, lastName, firstName, company,
					street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withDates(String invoice, String due) {
			return new Invoice(number, invoice, subject, amount, status, dunning, due, lastName, firstName, company,
					street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withReference(String v) {
			return new Invoice(number, invoiceDate, subject, amount, status, dunning, dueDate, lastName, firstName,
					company, street, postalCode, city, country, email, salutation, memberStatus, openAmount, v,
					shipping, changedAt, id);
		}

		public Invoice withId(String v) {
			return new Invoice(number, invoiceDate, subject, amount, status, dunning, dueDate, lastName, firstName,
					company, street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference,
					shipping, changedAt, v);
		}

		public Invoice withSubject(String v) {
			return new Invoice(number, invoiceDate, v, amount, status, dunning, dueDate, lastName, firstName, company,
					street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withMemberStatus(String v) {
			return new Invoice(number, invoiceDate, subject, amount, status, dunning, dueDate, lastName, firstName,
					company, street, postalCode, city, country, email, salutation, v, openAmount, reference, shipping,
					changedAt, id);
		}

		public Invoice withShipping(String v) {
			return new Invoice(number, invoiceDate, subject, amount, status, dunning, dueDate, lastName, firstName,
					company, street, postalCode, city, country, email, salutation, memberStatus, openAmount, reference,
					v, changedAt, id);
		}

	}

	/** Clubdesk IDs of the standard rows; tests create members with some of them. */
	public static final String ID_JACKET = "1000123";
	public static final String ID_PARTIAL = "1000124";
	public static final String ID_PAID = "1000125";
	public static final String ID_CANCELLED = "1000126";
	public static final String ID_DRAFT = "1000127";
	public static final String ID_SPONSOR = "1000128";
	public static final String ID_NO_COUNTRY = "1000129";
	public static final String ID_POSTAL_CODE = "1000130";
	/** Not in any member export: a former member. */
	public static final String ID_UNKNOWN = "1099999";
	public static final String ID_BAD_CHECK_DIGIT = "1000131";
	public static final String ID_HIGHEST = "1000132";

	/** Rows of {@link #invoices()}: 9 to import, 1 draft (skipped), 1 with a wrong check digit (error). */
	public static final int ROWS = 11;
	public static final int NEW = 9;
	/** Sum of the open amounts of the new, not cancelled invoices. */
	public static final String OPEN_TOTAL = "2390.00";
	public static final long HIGHEST_NUMBER = 1281;

	private ClubdeskInvoiceCsvFixture() {
	}

	/** One case per status and special case of the real export. */
	public static List<Invoice> invoices() {
		return List.of(
				person("1200", "Trainerjacke", "85.00", "Gestellt", "85.00", "Muster", "Ana", ID_JACKET)
					.withDates("01.06.2026", "30.06.2026"),
				person("1201", "Mitgliederbeitrag 2026", "200.00", "Teilweise bezahlt", "120.00", "Beispiel", "Mila",
						ID_PARTIAL),
				person("1202", "Mitgliederbeitrag 2026", "360.00", "Bezahlt", "", "Probst", "Jonas", ID_PAID),
				person("1203", "Mitgliederbeitrag 2026", "280.00", "Storniert", "280.00", "Keller", "Lea", ID_CANCELLED),
				person("1204", "Mitgliederbeitrag 2027", "100.00", "Entwurf", "100.00", "Graf", "Tim", ID_DRAFT),
				company("1205", "Sponsoring 2026", "1'600.00", "Beispiel Bau AG", ID_SPONSOR),
				new Invoice("1206", "15.05.2026", "Trainerjacke", "85.00", "Gestellt", "", "15.06.2026", "Huber", "Nina",
						"", "Seeweg 4", "4500", "Solothurn", "", "", "Frau", "Aktivmitglied", "85.00",
						reference(1206), "E-Mail", "16.05.2026 10:00", ID_NO_COUNTRY),
				new Invoice("1207", "15.03.2026", "Mitgliederbeitrag 2026", "200.00", "Gestellt", "", "15.04.2026",
						"Meier", "Luka", "", "Bachweg 9", "4500 ", "Solothurn", "Schweiz", "luka@example.ch", "Herr",
						"Aktivmitglied", "200.00", reference(1207), "E-Mail", "16.03.2026 10:00", ID_POSTAL_CODE),
				person("1208", "Mitgliederbeitrag 2026", "100.00", "Gestellt", "100.00", "Alt", "Vera", ID_UNKNOWN)
					.withMemberStatus("Ehemaliges Mitglied"),
				person("1209", "Trainerjacke", "85.00", "Gestellt", "85.00", "Fehler", "Ivo", ID_BAD_CHECK_DIGIT)
					.withReference(wrongCheckDigit(reference(1209))),
				person("1281", "Mitgliederbeitrag 2026", "200.00", "Gestellt", "200.00", "Zuletzt", "Eva", ID_HIGHEST));
	}

	/** A person with an address in Solothurn, invoice date 15.03.2026, due 15.04.2026. */
	public static Invoice person(String number, String subject, String amount, String status, String open,
			String lastName, String firstName, String id) {
		return new Invoice(number, "15.03.2026", subject, amount, status, "", "15.04.2026", lastName, firstName, "",
				"Dorfstrasse " + (Integer.parseInt(number) % 50 + 1), "4500", "Solothurn", "Schweiz",
				firstName.toLowerCase() + "@example.ch", "Frau", "Aktivmitglied", open,
				reference(Long.parseLong(number)), "E-Mail", "16.03.2026 10:00", id);
	}

	/** A company (sponsor) without first and last name. */
	public static Invoice company(String number, String subject, String amount, String name, String id) {
		return new Invoice(number, "01.02.2026", subject, amount, "Gestellt", "", "03.03.2026", "", "", name,
				"Industriestrasse 12", "4528", "Zuchwil", "Schweiz", "buchhaltung@example.ch", "", "Kein Mitglied",
				amount, reference(Long.parseLong(number)), "E-Mail", "02.02.2026 08:30", id);
	}

	/** A Clubdesk QR reference: prefix, digit 0 (not the ClubNesh marker 7), number, check digit. */
	public static String reference(long number) {
		String n = Long.toString(number);
		String body = PREFIX + "0".repeat(26 - PREFIX.length() - n.length()) + n;
		return body + mod10(body);
	}

	public static String wrongCheckDigit(String reference) {
		int check = reference.charAt(26) - '0';
		return reference.substring(0, 26) + (check + 1) % 10;
	}

	public static String csv() {
		return csv(invoices(), ',');
	}

	public static String csv(List<Invoice> invoices) {
		return csv(invoices, ',');
	}

	public static String csv(List<Invoice> invoices, char separator) {
		var sb = new StringBuilder();
		line(sb, HEADER, separator);
		for (Invoice i : invoices) {
			line(sb, row(i), separator);
		}
		return sb.toString();
	}

	static List<String> row(Invoice i) {
		boolean company = !i.company().isEmpty();
		String recipient = company ? i.company() : (i.lastName() + " " + i.firstName()).trim();
		var row = new ArrayList<String>(HEADER.size());
		row.add(i.number());
		row.add(i.invoiceDate());
		row.add(recipient);
		row.add(i.subject());
		row.add(i.amount());
		row.add(i.status());
		row.add(i.dunning());
		row.add(i.dueDate());
		row.add(i.lastName());
		row.add(i.firstName());
		row.add(i.company());
		row.add(company ? "" : "01.06.1990"); // Geburtsdatum
		row.add(company ? "" : "1990"); // Jahrgang
		row.add(i.street());
		row.add(""); // Adress-Zusatz
		row.add(i.postalCode());
		row.add(i.city());
		row.add(i.country());
		row.add(""); // Telefon Privat
		row.add(""); // Telefon Geschäft
		row.add(company ? "" : "079 100 10 01"); // Telefon Mobil
		row.add(""); // Fax
		row.add(i.email());
		row.add(""); // E-Mail Alternativ
		row.add(i.memberStatus());
		row.add(""); // Eintritt
		row.add(company ? "" : "Frau".equals(i.salutation()) ? "weiblich" : "männlich");
		row.add(""); // Zivilstand
		row.add(""); // Nationalität
		row.add(i.salutation());
		row.add(""); // Briefanrede
		row.add(""); // Benutzer-Id
		row.add(""); // Austritt
		row.add(company ? "www.example.ch" : "");
		row.add("Nein"); // Nie mahnen
		row.add(""); // IBAN
		row.add(""); // BIC
		row.add(""); // Kontoinhaber
		row.add("Nein"); // SEPA-Lastschrift erlauben
		row.add(""); // Mandatsreferenz
		row.add(""); // Mandat Unterschriftsdatum
		row.add(""); // Lastschriftart
		row.add(""); // Letzter Lastschrifteinzug
		row.add(""); // Titel
		row.add(""); // IBAN (maskiert)
		row.add(""); // Abgeschlossen am
		row.add("Briefpost"); // Kommunikationsart
		row.add(i.changedAt()); // [Letzte Änderung]
		row.add(EDITOR);
		row.add(i.openAmount());
		row.add(""); // Überbezahlt Betrag
		row.add(""); // Abgeschrieben Betrag
		row.add("QR-Rechnung mit QR-Referenz");
		row.add(i.reference());
		row.add(i.shipping());
		row.add(i.changedAt()); // Erstellt am
		row.add(i.changedAt()); // Geändert am
		row.add(i.id());
		return row;
	}

	private static int mod10(String digits) {
		int carry = 0;
		for (char c : digits.toCharArray()) {
			carry = MOD10[(carry + c - '0') % 10];
		}
		return (10 - carry) % 10;
	}

	private static void line(StringBuilder sb, List<String> fields, char separator) {
		for (int i = 0; i < fields.size(); i++) {
			if (i > 0) {
				sb.append(separator);
			}
			sb.append('"').append(fields.get(i).replace("\"", "\"\"")).append('"');
		}
		sb.append('\n');
	}

}
