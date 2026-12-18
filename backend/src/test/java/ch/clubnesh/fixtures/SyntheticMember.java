package ch.clubnesh.fixtures;

import java.time.LocalDate;
import java.util.List;

/**
 * One synthetic member in the structure of a Clubdesk export row (design decision 14). All names, addresses and
 * numbers are invented.
 *
 * @param clubdeskId value of the {@code [Id]} column
 * @param lastName may be empty for companies
 * @param company may be empty for persons
 * @param groups group memberships with an optional function, in Clubdesk order
 * @param passive {@code Passivmitglied} instead of {@code Aktivmitglied}
 * @param remarks raw {@code Bemerkungen} text, e.g. "Mama: Ana Muster"
 * @param scenario what this member stands for in the dataset, e.g. "P1-3 adult"; not exported
 */
public record SyntheticMember(
		int clubdeskId,
		String lastName,
		String firstName,
		String company,
		String street,
		String postalCode,
		String city,
		String phonePrivate,
		String phoneMobile,
		String salutation,
		String gender,
		LocalDate birthDate,
		String email,
		List<GroupAssignment> groups,
		boolean passive,
		String remarks,
		String shipping,
		String website,
		String role,
		String scenario) {

	/** A group membership as written in {@code [Gruppen]}: {@code Name} or {@code Name (Funktion)}. */
	public record GroupAssignment(String group, String function) {

		public static GroupAssignment of(String group) {
			return new GroupAssignment(group, null);
		}

		public static GroupAssignment of(String group, String function) {
			return new GroupAssignment(group, function);
		}

		String clubdeskText() {
			return function == null ? group : group + " (" + function + ")";
		}

	}

	/** Full name as used by guardians' remarks and payer names ("Vorname Nachname"). */
	public String fullName() {
		return (firstName + " " + lastName).trim();
	}

	public boolean inGroup(String group) {
		return groups.stream().anyMatch(g -> g.group().equals(group));
	}

}
