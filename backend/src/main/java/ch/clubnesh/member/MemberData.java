package ch.clubnesh.member;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A member as the admin edits it (spec member-management). {@code number}, {@code displayName}, the current groups and
 * the household are read-only and ignored on save.
 */
public record MemberData(
		UUID id,
		Long number,
		String externalId,
		String displayName,
		String salutation,
		String title,
		String firstName,
		String lastName,
		String company,
		String street,
		String addressExtra,
		String postalCode,
		String city,
		String country,
		String nationality,
		String phonePrivate,
		String phoneMobile,
		String phoneBusiness,
		String fax,
		String email,
		String emailAlt,
		String gender,
		LocalDate birthDate,
		String civilStatus,
		LocalDate entryDate,
		LocalDate exitDate,
		String status,
		String remarks,
		String website,
		boolean neverRemind,
		String shipping,
		String iban,
		String bic,
		String accountHolder,
		List<Guardian> guardians,
		Map<String, String> customFields,
		List<GroupMembership> groups,
		UUID householdId) {

	/**
	 * A guardian. If {@code linkedMemberId} is set, name and contact data come from that member and are not stored
	 * twice.
	 */
	public record Guardian(String relation, UUID linkedMemberId, String name, String email, String phone, String street,
			String postalCode, String city) {
	}

	/** A current group membership, with the function written as in Clubdesk ("Name (Funktion)"). */
	public record GroupMembership(UUID groupId, String group, String function, boolean leader, LocalDate validFrom,
			LocalDate validTo) {
	}

	public String nameForLists() {
		return displayName;
	}

}
