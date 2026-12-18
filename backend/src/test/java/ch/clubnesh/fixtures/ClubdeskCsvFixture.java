package ch.clubnesh.fixtures;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import ch.clubnesh.fixtures.SyntheticMember.GroupAssignment;

/**
 * Writes members as a Clubdesk member export: UTF-8 without BOM, separator {@code ,}, every field in double quotes,
 * LF line ends, the 45 columns below, dates as {@code dd.MM.yyyy} (structure of the real export, design "Context").
 */
public final class ClubdeskCsvFixture {

	/** The 45 column headers of the Clubdesk export, in order. */
	public static final List<String> HEADER = List.of("Nachname", "Vorname", "Firma", "Adresse", "PLZ", "Ort",
			"Telefon Privat", "Telefon Mobil", "Anrede", "Titel", "Briefanrede", "Benutzer-Id", "Adress-Zusatz", "Land",
			"Nationalität", "Telefon Geschäft", "Fax", "E-Mail", "E-Mail Alternativ", "[Gruppen]", "Status", "[Rolle]",
			"Eintritt", "Mitgliedsjahre", "Austritt", "Zivilstand", "Geschlecht", "Geburtsdatum", "Jahrgang", "Alter",
			"Bemerkungen", "Firmen-Webseite", "Nie mahnen", "IBAN", "BIC", "Kontoinhaber", "Versandart",
			"[Erstellt am]", "[Erstellt durch]", "[Geändert am]", "[Geändert durch]", "E-Mail Verein", "[Id]",
			"[Zuletzt geändert am]", "[Zuletzt geändert von]");

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy");
	private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
	private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss");
	private static final String EDITOR = "Verwaltung Beispielverein";

	private ClubdeskCsvFixture() {
	}

	/** The synthetic club as Clubdesk export. */
	public static String csv() {
		return csv(SyntheticClub.members(), UnaryOperator.identity());
	}

	/**
	 * Members as Clubdesk export, after {@code change} has been applied to each one (e.g. new phone numbers for the
	 * scenario "Wiederholter Import aktualisiert").
	 */
	public static String csv(List<SyntheticMember> members, UnaryOperator<SyntheticMember> change) {
		var sb = new StringBuilder();
		line(sb, HEADER);
		for (SyntheticMember m : members) {
			line(sb, row(change.apply(m)));
		}
		return sb.toString();
	}

	static List<String> row(SyntheticMember m) {
		LocalDate birth = m.birthDate();
		LocalDateTime created = LocalDateTime.of(2021, 3, 1, 9, 0).plusHours(m.clubdeskId() % 9_000);
		boolean hasLogin = !m.role().equals("Gast (kein Login)") && !m.email().isEmpty() && birth != null
				&& Period.between(birth, SyntheticClub.EXPORT_DATE).getYears() >= 18;
		String userId = hasLogin ? login(m) : "";
		var row = new ArrayList<String>(HEADER.size());
		row.add(m.lastName());
		row.add(m.firstName());
		row.add(m.company());
		row.add(m.street());
		row.add(m.postalCode());
		row.add(m.city());
		row.add(m.phonePrivate());
		row.add(m.phoneMobile());
		row.add(m.salutation());
		row.add(""); // Titel
		row.add(""); // Briefanrede
		row.add(userId);
		row.add(m.scenario().equals("company") && m.company().contains("Niederlassung") ? "zuhanden Buchhaltung" : "");
		row.add(m.clubdeskId() % 6 == 0 ? "" : "Schweiz");
		row.add(""); // Nationalität
		row.add(""); // Telefon Geschäft
		row.add(""); // Fax
		row.add(m.email());
		row.add(m.clubdeskId() % 97 == 0 ? "alt." + m.email() : "");
		row.add(m.groups().stream().map(GroupAssignment::clubdeskText).collect(Collectors.joining(", ")));
		row.add(m.passive() ? "Passivmitglied" : "Aktivmitglied");
		row.add(m.role());
		row.add(""); // Eintritt: empty everywhere in the real export
		row.add(""); // Mitgliedsjahre
		row.add(""); // Austritt
		row.add(""); // Zivilstand
		row.add(m.gender());
		row.add(birth == null ? "" : DATE.format(birth));
		row.add(birth == null ? "" : String.valueOf(birth.getYear()));
		row.add(birth == null ? "" : String.valueOf(Period.between(birth, SyntheticClub.EXPORT_DATE).getYears()));
		row.add(m.remarks());
		row.add(m.website());
		row.add("Nein");
		row.add(""); // IBAN
		row.add(""); // BIC
		row.add(""); // Kontoinhaber
		row.add(m.shipping());
		row.add(MINUTES.format(created));
		row.add(EDITOR);
		row.add(MINUTES.format(created.plusDays(30)));
		row.add(EDITOR);
		row.add(hasLogin ? userId + "@beispielverein.example.ch" : "");
		row.add(String.valueOf(m.clubdeskId()));
		row.add(SECONDS.format(created.plusDays(30).plusSeconds(17)));
		row.add(EDITOR);
		return row;
	}

	private static String login(SyntheticMember m) {
		return (m.firstName() + "." + m.lastName()).toLowerCase().replaceAll("[^a-z.]", "");
	}

	private static void line(StringBuilder sb, List<String> fields) {
		for (int i = 0; i < fields.size(); i++) {
			if (i > 0) {
				sb.append(',');
			}
			sb.append('"').append(fields.get(i).replace("\"", "\"\"")).append('"');
		}
		sb.append('\n');
	}

}
