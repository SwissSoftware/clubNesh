package ch.clubnesh.group;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a trainer sees of a member of his group (spec training-groups, "Mitgliederdaten für Trainer"): no address and
 * no invoice data, but phone numbers, guardians with contact data, remarks and custom fields.
 */
public record MemberForTrainer(
		UUID membershipId,
		UUID memberId,
		long number,
		String displayName,
		String firstName,
		String lastName,
		Integer birthYear,
		String phonePrivate,
		String phoneMobile,
		String email,
		List<GuardianContact> guardians,
		String remarks,
		Map<String, String> customFields,
		UUID functionId,
		String function,
		boolean leader,
		LocalDate validFrom,
		LocalDate validTo) {

	public record GuardianContact(String relation, String name, String phone, String email) {
	}

}
