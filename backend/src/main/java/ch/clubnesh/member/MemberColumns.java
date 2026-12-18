package ch.clubnesh.member;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Column names of member CSV files: the Clubdesk export (design decision 13) and the ClubNesh export, which uses the
 * same names plus own columns. Maps each column to a {@code member} column and converts values both ways.
 */
final class MemberColumns {

	static final String LAST_NAME = "Nachname";
	static final String COMPANY = "Firma";
	static final String GROUPS = "[Gruppen]";
	static final String STATUS = "Status";
	static final String REMARKS = "Bemerkungen";
	static final String ID = "[Id]";
	static final String NUMBER = "Mitgliedernummer";
	static final String HOUSEHOLD = "Haushalt";
	static final String CUSTOM_PREFIX = "Zusatzfeld: ";
	static final List<String> GUARDIAN_PARTS = List.of("Beziehung", "Name", "E-Mail", "Telefon", "Adresse", "PLZ", "Ort",
			"Mitgliedernummer");

	enum Kind {
		TEXT, DATE, GENDER, STATUS, YES_NO, SHIPPING
	}

	record Column(String header, String dbColumn, Kind kind) {
	}

	/** Columns mapped to {@code member}, in export order (Clubdesk names). */
	static final List<Column> MEMBER = List.of(
			new Column(LAST_NAME, "last_name", Kind.TEXT),
			new Column("Vorname", "first_name", Kind.TEXT),
			new Column(COMPANY, "company", Kind.TEXT),
			new Column("Adresse", "street", Kind.TEXT),
			new Column("PLZ", "postal_code", Kind.TEXT),
			new Column("Ort", "city", Kind.TEXT),
			new Column("Telefon Privat", "phone_private", Kind.TEXT),
			new Column("Telefon Mobil", "phone_mobile", Kind.TEXT),
			new Column("Anrede", "salutation", Kind.TEXT),
			new Column("Titel", "title", Kind.TEXT),
			new Column("Adress-Zusatz", "address_extra", Kind.TEXT),
			new Column("Land", "country", Kind.TEXT),
			new Column("Nationalität", "nationality", Kind.TEXT),
			new Column("Telefon Geschäft", "phone_business", Kind.TEXT),
			new Column("Fax", "fax", Kind.TEXT),
			new Column("E-Mail", "email", Kind.TEXT),
			new Column("E-Mail Alternativ", "email_alt", Kind.TEXT),
			new Column(STATUS, "status", Kind.STATUS),
			new Column("Eintritt", "entry_date", Kind.DATE),
			new Column("Austritt", "exit_date", Kind.DATE),
			new Column("Zivilstand", "civil_status", Kind.TEXT),
			new Column("Geschlecht", "gender", Kind.GENDER),
			new Column("Geburtsdatum", "birth_date", Kind.DATE),
			new Column("Firmen-Webseite", "website", Kind.TEXT),
			new Column("Nie mahnen", "never_remind", Kind.YES_NO),
			new Column("IBAN", "iban", Kind.TEXT),
			new Column("BIC", "bic", Kind.TEXT),
			new Column("Kontoinhaber", "account_holder", Kind.TEXT),
			new Column("Versandart", "shipping", Kind.SHIPPING),
			new Column(ID, "external_id", Kind.TEXT));

	static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");

	private MemberColumns() {
	}

	static String guardianColumn(int position, String part) {
		return "Erziehungsberechtigte " + position + " " + part;
	}

	/** Thrown for a value that cannot be read; the message is the text key. */
	static final class BadValue extends RuntimeException {

		private static final long serialVersionUID = 1L;

		BadValue(String key) {
			super(key, null, false, false);
		}

	}

	static Object parse(Kind kind, String raw) {
		String v = raw == null ? "" : raw.trim();
		return switch (kind) {
			case TEXT -> v.isEmpty() ? null : v;
			case DATE -> v.isEmpty() ? null : date(v);
			case GENDER -> switch (v.toLowerCase(Locale.ROOT)) {
				case "" -> null;
				case "weiblich", "w", "f", "frau" -> "FEMALE";
				case "männlich", "maennlich", "m", "mann" -> "MALE";
				case "divers", "andere", "anderes", "d" -> "OTHER";
				default -> throw new BadValue("error.import.gender");
			};
			case STATUS -> switch (v.toLowerCase(Locale.ROOT)) {
				case "", "aktivmitglied", "aktiv" -> "ACTIVE";
				case "passivmitglied", "passiv" -> "PASSIVE";
				case "ausgetreten" -> "LEFT";
				default -> throw new BadValue("error.import.status");
			};
			case YES_NO -> switch (v.toLowerCase(Locale.ROOT)) {
				case "", "nein", "no", "false", "0" -> Boolean.FALSE;
				case "ja", "yes", "true", "1" -> Boolean.TRUE;
				default -> throw new BadValue("error.import.yesNo");
			};
			case SHIPPING -> switch (v.toLowerCase(Locale.ROOT)) {
				case "", "e-mail", "email" -> "EMAIL";
				case "post", "brief" -> "POST";
				default -> throw new BadValue("error.import.shipping");
			};
		};
	}

	static String format(Kind kind, Object value) {
		if (value == null) {
			return kind == Kind.YES_NO ? "Nein" : "";
		}
		return switch (kind) {
			case TEXT -> value.toString();
			case DATE -> DATE.format((LocalDate) value);
			case GENDER -> switch (value.toString()) {
				case "FEMALE" -> "weiblich";
				case "MALE" -> "männlich";
				default -> "divers";
			};
			case STATUS -> switch (value.toString()) {
				case "PASSIVE" -> "Passivmitglied";
				case "LEFT" -> "Ausgetreten";
				default -> "Aktivmitglied";
			};
			case YES_NO -> Boolean.TRUE.equals(value) ? "Ja" : "Nein";
			case SHIPPING -> "POST".equals(value) ? "Post" : "E-Mail";
		};
	}

	static LocalDate date(String v) {
		try {
			return CustomFieldService.parseDate(v);
		}
		catch (java.time.DateTimeException | NumberFormatException e) {
			throw new BadValue("error.import.date");
		}
	}

	/** A group with optional function, as written in Clubdesk's {@code [Gruppen]}. */
	record GroupRef(String group, String function) {

		String text() {
			return function == null ? group : group + " (" + function + ")";
		}

	}

	/**
	 * Parses "Vorstand (Präsident(in)), 1. Ansambl (Umetnicki Rukovodilac), Rekreativni Ansambl". Commas inside
	 * parentheses do not separate; the function is the last parenthesized part and keeps inner parentheses.
	 */
	static List<GroupRef> parseGroups(String text) {
		var result = new ArrayList<GroupRef>();
		if (text == null || text.isBlank()) {
			return result;
		}
		var parts = new ArrayList<String>();
		int depth = 0;
		var current = new StringBuilder();
		for (char c : text.toCharArray()) {
			if (c == '(') {
				depth++;
			}
			else if (c == ')') {
				depth = Math.max(0, depth - 1);
			}
			if (c == ',' && depth == 0) {
				parts.add(current.toString());
				current.setLength(0);
			}
			else {
				current.append(c);
			}
		}
		parts.add(current.toString());
		for (String raw : parts) {
			String part = raw.trim();
			if (part.isEmpty()) {
				continue;
			}
			if (part.endsWith(")")) {
				int level = 0;
				for (int i = part.length() - 1; i >= 0; i--) {
					char c = part.charAt(i);
					if (c == ')') {
						level++;
					}
					else if (c == '(') {
						level--;
						if (level == 0) {
							String name = part.substring(0, i).trim();
							String function = part.substring(i + 1, part.length() - 1).trim();
							if (!name.isEmpty()) {
								result.add(new GroupRef(name, function.isEmpty() ? null : function));
								part = null;
							}
							break;
						}
					}
				}
			}
			if (part != null) {
				result.add(new GroupRef(part, null));
			}
		}
		return result;
	}

	/** Header position by name; missing columns are absent. */
	static Map<String, Integer> index(List<String> header) {
		var map = new LinkedHashMap<String, Integer>();
		for (int i = 0; i < header.size(); i++) {
			map.putIfAbsent(header.get(i), i);
		}
		return map;
	}

}
