package ch.clubnesh.fixtures;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import ch.clubnesh.fixtures.SyntheticMember.GroupAssignment;

/**
 * Deterministic synthetic club in the structure of the pilot club's Clubdesk export (design, section "Context", and
 * decision 14): 147 rows, 138 active and 9 passive, groups with functions, guardians and shoe sizes in the remarks,
 * households with the same and with mixed last names, companies, missing birth dates and one row with neither last
 * name nor company.
 * <p>
 * The households are built so that the fee calculation with the club's rules (see {@link #FEE_REFERENCE_DATE}) gives
 * exactly {@link #EXPECTED_FAMILY_PACKAGE_1} × "Familienpaket 1", {@link #EXPECTED_FAMILY_PACKAGE_2} × "Familienpaket
 * 2" and {@link #EXPECTED_SINGLE_CHILD_INVOICES} invoices for children without a liable adult (task 7.4).
 */
public final class SyntheticClub {

	public static final String DECIJI = "Deciji Ansambl";
	public static final String PRIPREMNI = "Pripremni Ansambl";
	public static final String PRVI = "1. Ansambl";
	public static final String REKREATIVNI = "Rekreativni Ansambl";
	public static final String PASIVNI = "Pasivni Clanovi";
	public static final String VORSTAND = "Vorstand";
	public static final String SPONSOREN = "Sponsoren";
	public static final String LEADER = "Umetnicki Rukovodilac";

	/** Day of the export; {@code Alter} and {@code Jahrgang} are computed for it. */
	public static final LocalDate EXPORT_DATE = LocalDate.of(2026, 12, 18);

	/** Reference date of the main fee run the expected counts belong to. */
	public static final LocalDate FEE_REFERENCE_DATE = LocalDate.of(2027, 1, 1);

	public static final int EXPECTED_ROWS = 147;
	public static final int EXPECTED_FAMILY_PACKAGE_1 = 11;
	public static final int EXPECTED_FAMILY_PACKAGE_2 = 7;
	public static final int EXPECTED_SINGLE_CHILD_INVOICES = 34;

	private static final String[] FEMALE = { "Ana", "Mila", "Jelena", "Sara", "Lea", "Nina", "Maja", "Elena", "Laura",
			"Sofia", "Tamara", "Ivana", "Katarina", "Lena", "Mia", "Nora", "Vesna", "Zora", "Petra", "Dragana" };
	private static final String[] MALE = { "Marko", "Luka", "Nikola", "Stefan", "Jonas", "Noah", "Milan", "David",
			"Filip", "Lukas", "Aleksandar", "Dario", "Tim", "Nenad", "Ivan", "Leon", "Elias", "Petar", "Simon", "Goran" };
	private static final String[] LAST = { "Muster", "Beispiel", "Probst", "Ilic", "Novak", "Kovac", "Meier", "Keller",
			"Brunner", "Jovic", "Petrovic", "Savic", "Huber", "Graf", "Frei", "Moser", "Lukic", "Stojanovic", "Weber",
			"Baumann", "Gerber", "Simic", "Zimmermann", "Markovic", "Schmid", "Fischer", "Tomic", "Popovic", "Roth",
			"Vogel", "Dukic", "Bauer", "Steiner", "Kaufmann", "Nikolic", "Wyss", "Mitrovic", "Lehmann", "Pavlovic",
			"Kuhn", "Bosnjak", "Hofer", "Radic", "Schneider", "Vukovic", "Arnold", "Stankovic", "Zbinden", "Djuric",
			"Marti", "Ristic", "Sutter", "Milic", "Egli", "Todorovic", "Bieri", "Jankovic", "Wenger", "Babic",
			"Ammann", "Peric", "Kunz", "Lazic", "Hess", "Maric", "Suter", "Vasic", "Studer", "Bogdanovic", "Imhof",
			"Zivkovic", "Kessler", "Pejic", "Rüegg", "Grubisic", "Widmer", "Kostic", "Bühler", "Matic", "Schärer" };
	private static final String[] STREETS = { "Hauptstrasse", "Bahnhofstrasse", "Dorfstrasse", "Schulweg",
			"Kirchgasse", "Lindenweg", "Gartenstrasse", "Birkenweg", "Bergstrasse", "Seestrasse", "Rosenweg",
			"Wiesenstrasse" };
	private static final String[][] TOWNS = { { "4500", "Solothurn" }, { "2540", "Grenchen" }, { "4600", "Olten" },
			{ "3000", "Bern" }, { "2502", "Biel/Bienne" }, { "4528", "Zuchwil" } };

	private final Random random = new Random(20261218);
	private final List<SyntheticMember> members = new ArrayList<>();
	private int nextId = 4_100_001;
	private int nextHouse = 1;
	private int nextLastName;
	private int nextPhone = 1001;

	private SyntheticClub() {
	}

	/** The 147 synthetic members, always the same for every call. */
	public static List<SyntheticMember> members() {
		var club = new SyntheticClub();
		club.build();
		return Collections.unmodifiableList(club.members);
	}

	private void build() {
		// 11 households "Familienpaket 1": one liable adult with 1 or 2 children up to 16.
		for (int i = 0; i < 11; i++) {
			String last = lastName();
			Address home = i == 3 ? address().onStreet("Hauptstrasse") : address();
			boolean leader = i == 0;
			var mother = person("P1-" + i + " adult", last, female(), "Frau", "weiblich", adultBirth(), home,
					leader ? List.of(GroupAssignment.of(DECIJI, LEADER)) : List.of(GroupAssignment.of(REKREATIVNI)),
					"", true);
			if (i == 1 || i == 2) {
				// Second adult who is only in the board: no fee, so the household stays "Familienpaket 1".
				person("P1-" + i + " board", last, male(), "Herr", "männlich", adultBirth(), home,
						List.of(GroupAssignment.of(VORSTAND, "Vorstandsmitglied")), "", true);
			}
			int children = i < 4 ? 2 : 1;
			for (int c = 0; c < children; c++) {
				// Household 3 writes the street differently for the child ("Str." instead of "strasse").
				Address childHome = i == 3 ? home.abbreviated() : home;
				child("P1-" + i + " child", last, childHome, "Mama: " + mother.fullName(), c == 0 && i % 3 == 0);
			}
		}

		// 7 households "Familienpaket 2": two liable adults with 1 or 2 children.
		for (int i = 0; i < 7; i++) {
			String last = lastName();
			Address home = address();
			var mother = person("P2-" + i + " adult", last, female(), "Frau", "weiblich", adultBirth(), home,
					List.of(GroupAssignment.of(PRVI)), "", true);
			List<GroupAssignment> fatherGroups = i == 1
					? List.of(GroupAssignment.of(PRIPREMNI, LEADER), GroupAssignment.of(PRVI, LEADER))
					: List.of(GroupAssignment.of(i % 2 == 0 ? PRVI : REKREATIVNI));
			var father = person("P2-" + i + " adult", last, male(), "Herr", "männlich", adultBirth(), home, fatherGroups,
					"", true);
			if (i == 0) {
				// Third liable adult: pays the group fee on top of "Familienpaket 2".
				person("P2-" + i + " extra adult", last, female(), "Frau", "weiblich",
						LocalDate.of(1958, 3, 14), home, List.of(GroupAssignment.of(REKREATIVNI)), "", false);
			}
			int children = i < 3 ? 2 : 1;
			for (int c = 0; c < children; c++) {
				String remark = c == 0 ? "Mama: " + mother.fullName() : "Tata: " + father.fullName();
				child("P2-" + i + " child", last, home, remark, i == 4);
			}
		}

		// 34 children without a liable adult: 22 alone, 6 pairs of siblings. The guardians are not members.
		for (int i = 0; i < 22; i++) {
			child("single child", lastName(), address(), guardianRemark(i), i % 4 == 0);
		}
		for (int i = 0; i < 6; i++) {
			String last = lastName();
			Address home = address();
			String remark = "Mama: " + female() + " " + last;
			child("sibling child", last, home, remark, false);
			child("sibling child", last, home, i == 0 ? "Baba: " + female() + " " + last : remark, i % 2 == 0);
		}

		// 17-year-olds are no longer children; one lives with a dancing mother (no package).
		String teenLast = lastName();
		Address teenHome = address();
		person("teen mother", teenLast, female(), "Frau", "weiblich", adultBirth(), teenHome,
				List.of(GroupAssignment.of(REKREATIVNI)), "", true);
		person("teen", teenLast, female(), "Frau", "weiblich", LocalDate.of(2009, 6, 2), teenHome,
				List.of(GroupAssignment.of(PRVI)), "", true);
		for (int i = 0; i < 2; i++) {
			person("teen", lastName(), male(), "Herr", "männlich", LocalDate.of(2009, 4 + i, 20), address(),
					List.of(GroupAssignment.of(PRVI)), "Schuhgrösse: " + (42 + i), true);
		}

		// 4 addresses with two adults of different last names (household suggestion, never merged automatically).
		mixedPair(List.of(GroupAssignment.of(PRVI)), List.of(GroupAssignment.of(PASIVNI)), true);
		mixedPair(List.of(GroupAssignment.of(REKREATIVNI)), List.of(GroupAssignment.of(REKREATIVNI)), false);
		mixedPair(List.of(GroupAssignment.of(VORSTAND, "Koordinator(in)"), GroupAssignment.of(REKREATIVNI)),
				List.of(GroupAssignment.of(PRVI)), false);
		mixedPair(List.of(GroupAssignment.of(PRVI)), List.of(GroupAssignment.of(REKREATIVNI)), false);

		// A couple with the same last name, both dancing, no children: household without package.
		String coupleLast = lastName();
		Address coupleHome = address();
		person("couple", coupleLast, female(), "Frau", "weiblich", adultBirth(), coupleHome,
				List.of(GroupAssignment.of(PRVI)), "", true);
		person("couple", coupleLast, male(), "Herr", "männlich", adultBirth(), coupleHome,
				List.of(GroupAssignment.of(PRVI)), "", true);

		// 8 passive members living alone (the 9th is in a mixed pair); one without birth date.
		for (int i = 0; i < 8; i++) {
			boolean woman = i % 2 == 0;
			passive("passive", lastName(), woman ? female() : male(), woman, i < 1 ? null : adultBirth(), address());
		}

		// Sponsors: 4 companies (no last name, no birth date) and 2 persons without birth date.
		String[] companies = { "Gasthof Muster", "Bäckerei Beispiel AG", "Garage Probst & Söhne GmbH",
				"Muster Bau AG - Niederlassung Solothurn" };
		for (int i = 0; i < companies.length; i++) {
			company(companies[i], address(), i < 2 ? "www.example-" + (i + 1) + ".ch" : "", i == 3 ? "Post" : "E-Mail");
		}
		for (int i = 0; i < 2; i++) {
			person("sponsor person", lastName(), male(), "Herr", "männlich", null, address(),
					List.of(GroupAssignment.of(SPONSOREN)), "", true);
		}

		// One row with neither last name nor company: the import must reject it ("Import mit Fehlern").
		var address = address();
		add(new SyntheticMember(nextId++, "", "Unbekannt", "", address.street(), address.postalCode(), address.city(),
				"", "", "", "", null, "", List.of(), false, "", "E-Mail", "", "Gast (kein Login)", "invalid"));

		// The rest are single dancing adults: 4 more leaders, the president, 6 without birth date and others.
		String[] boardFunctions = { "Vize-Präsident(in)", "Buchhalter(in)", "Trachten Ekonom(in)" };
		int remaining = EXPECTED_ROWS - members.size();
		for (int i = 0; i < remaining; i++) {
			boolean woman = i % 3 != 0;
			List<GroupAssignment> groups;
			if (i == 0) {
				groups = List.of(GroupAssignment.of(VORSTAND, "Präsident(in)"), GroupAssignment.of(PRVI, LEADER),
						GroupAssignment.of(REKREATIVNI));
			} else if (i <= 4) {
				groups = List.of(GroupAssignment.of(i % 2 == 0 ? PRIPREMNI : REKREATIVNI, LEADER));
			} else if (i <= 7) {
				groups = List.of(GroupAssignment.of(VORSTAND, boardFunctions[i - 5]), GroupAssignment.of(PRVI));
			} else {
				groups = List.of(GroupAssignment.of(i % 2 == 0 ? PRVI : REKREATIVNI));
			}
			LocalDate birth = i >= 8 && i < 14 ? null : adultBirth();
			person(i >= 8 && i < 14 ? "adult without birth date" : "single adult", lastName(),
					woman ? female() : male(), woman ? "Frau" : "Herr", woman ? "weiblich" : "männlich", birth,
					address(), groups, i == 9 ? "Schuhgrösse: 39" : "", true);
		}
	}

	private SyntheticMember person(String scenario, String last, String first, String salutation, String gender,
			LocalDate birth, Address address, List<GroupAssignment> groups, String remarks, boolean withEmail) {
		boolean admin = scenario.equals("single adult") && groups.stream().anyMatch(g -> "Präsident(in)".equals(g.function()));
		String role = admin ? "Administrator" : groups.stream().anyMatch(g -> g.group().equals(VORSTAND)) ? "Vorstand"
				: "Standard Benutzer";
		return add(new SyntheticMember(nextId++, last, first, "", address.street(), address.postalCode(),
				address.city(), "", mobile(), salutation, gender, birth, withEmail ? email(first, last) : "", groups,
				false, remarks, "E-Mail", "", role, scenario));
	}

	private void child(String scenario, String last, Address address, String remark, boolean withShoeSize) {
		boolean girl = random.nextBoolean();
		// Born 2011-03 to 2020-12: 6 to 15 years old on the fee reference date.
		LocalDate birth = LocalDate.of(2011, 3, 1).plusDays(random.nextInt(3_500));
		String group = birth.isBefore(LocalDate.of(2017, 1, 1)) ? PRIPREMNI : DECIJI;
		String remarks = withShoeSize ? remark + "\nSchuhgrösse: " + (30 + random.nextInt(9)) : remark;
		String first = girl ? female() : male();
		// Older children sometimes have their own e-mail (17 minors in the real export).
		boolean ownEmail = birth.isBefore(LocalDate.of(2013, 6, 1));
		add(new SyntheticMember(nextId++, last, first, "", address.street(), address.postalCode(), address.city(), "",
				ownEmail ? mobile() : "", girl ? "Frau" : "Herr", girl ? "weiblich" : "männlich", birth,
				ownEmail ? email(first, last) : "", List.of(GroupAssignment.of(group)), false, remarks, "E-Mail", "",
				"Standard Benutzer", scenario));
	}

	private void passive(String scenario, String last, String first, boolean woman, LocalDate birth, Address address) {
		add(new SyntheticMember(nextId++, last, first, "", address.street(), address.postalCode(), address.city(),
				nextPhone % 5 == 0 ? "+41" + (310_000_000 + nextPhone++) : "", mobile(), woman ? "Frau" : "Herr",
				woman ? "weiblich" : "männlich", birth, email(first, last), List.of(GroupAssignment.of(PASIVNI)), true,
				"", "E-Mail", "", "Gast (kein Login)", scenario));
	}

	private void mixedPair(List<GroupAssignment> first, List<GroupAssignment> second, boolean secondPassive) {
		Address home = address();
		person("mixed pair", lastName(), female(), "Frau", "weiblich", adultBirth(), home, first, "", true);
		if (secondPassive) {
			passive("mixed pair", lastName(), male(), false, adultBirth(), home);
		} else {
			person("mixed pair", lastName(), male(), "Herr", "männlich", adultBirth(), home, second, "", true);
		}
	}

	private void company(String name, Address address, String website, String shipping) {
		add(new SyntheticMember(nextId++, "", "", name, address.street(), address.postalCode(), address.city(),
				"+41" + (320_000_000 + nextPhone++), "", "", "", null, "info@" + slug(name) + ".example.ch",
				List.of(GroupAssignment.of(SPONSOREN)), false, "", shipping, website, "Gast (kein Login)", "company"));
	}

	private SyntheticMember add(SyntheticMember member) {
		members.add(member);
		return member;
	}

	private String guardianRemark(int i) {
		String last = LAST[(i * 7 + 3) % LAST.length];
		return i % 9 == 4 ? "Tata: " + male() + " " + last : "Mama: " + female() + " " + last;
	}

	private String lastName() {
		// Unique per household, so households are only formed where the dataset wants them.
		return LAST[nextLastName++ % LAST.length] + (nextLastName > LAST.length ? "-" + nextLastName : "");
	}

	private String female() {
		return FEMALE[random.nextInt(FEMALE.length)];
	}

	private String male() {
		return MALE[random.nextInt(MALE.length)];
	}

	private LocalDate adultBirth() {
		return LocalDate.of(1972, 1, 1).plusDays(random.nextInt(9_500));
	}

	private Address address() {
		int house = nextHouse++;
		String[] town = TOWNS[house % TOWNS.length];
		// Some postal codes carry a trailing blank, as in the real export.
		return new Address(STREETS[house % STREETS.length] + " " + house, house % 17 == 0 ? town[0] + " " : town[0],
				town[1]);
	}

	private String mobile() {
		int n = nextPhone++;
		String digits = String.format("079%07d", 1_000_000 + n);
		// Two formats as in the real export: "079 123 45 67" and "0791234567".
		return n % 4 == 0 ? digits
				: digits.substring(0, 3) + " " + digits.substring(3, 6) + " " + digits.substring(6, 8) + " "
						+ digits.substring(8);
	}

	private static String email(String first, String last) {
		return slug(first) + "." + slug(last) + "@example.ch";
	}

	private static String slug(String text) {
		return text.toLowerCase().replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replaceAll("[^a-z0-9]+", "-")
				.replaceAll("^-|-$", "");
	}

	private record Address(String street, String postalCode, String city) {

		Address onStreet(String name) {
			return new Address(street.replaceFirst("^\\S+", name), postalCode, city);
		}

		/** Same address with "strasse" written as "str.", as members type it differently. */
		Address abbreviated() {
			return new Address(street.replace("strasse", "str."), postalCode, city);
		}

	}

}
