package ch.clubnesh.group;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import ch.clubnesh.member.MemberData;
import ch.clubnesh.member.MemberData.Guardian;

/**
 * A new member entered in a group (spec training-groups, "Angaben bei der Erfassung in der Gruppe"). Bank data, status
 * and links of guardians to members are missing on purpose: a linked guardian would show the trainer the contact data
 * of any member.
 */
public record NewGroupMember(
		String firstName,
		String lastName,
		LocalDate birthDate,
		String gender,
		String street,
		String addressExtra,
		String postalCode,
		String city,
		String phoneMobile,
		String phonePrivate,
		String email,
		List<NewGuardian> guardians,
		Map<String, String> customFields,
		String remarks,
		UUID functionId,
		LocalDate validFrom,
		boolean allowDuplicate) {

	public record NewGuardian(String relation, String name, String email, String phone) {
	}

	/** An active member who joins the club on {@code entryDate}. */
	MemberData toMember(LocalDate entryDate) {
		List<Guardian> contacts = guardians == null ? List.of()
				: guardians.stream()
					.map(g -> new Guardian(g.relation(), null, g.name(), g.email(), g.phone(), null, null, null))
					.toList();
		return new MemberData(null, null, null, null, null, null, firstName, lastName, null, street, addressExtra,
				postalCode, city, null, null, phonePrivate, phoneMobile, null, null, email, null, gender, birthDate,
				null, entryDate, null, "ACTIVE", remarks, null, false, null, null, null, null, contacts, customFields,
				List.of(), null);
	}

}
