package ch.clubnesh.member;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.common.ApiException;

/**
 * Deleting a member (spec member-management, "Mitglied löschen"): without invoices the member is deleted; with issued
 * or cancelled invoices his personal data is removed instead and the invoices stay with amount and status (they are
 * accounting records and keep their frozen snapshot).
 */
@Service
@Transactional
public class MemberDeletion {

	public record Result(boolean deleted, boolean anonymized) {
	}

	private final JdbcClient jdbc;
	private final HouseholdService households;
	private final Audit audit;
	private final Clock clock;

	MemberDeletion(JdbcClient jdbc, HouseholdService households, Audit audit, Clock clock) {
		this.jdbc = jdbc;
		this.households = households;
		this.audit = audit;
		this.clock = clock;
	}

	public Result delete(UUID id) {
		record M(long number, String firstName, String lastName, String company, String email, String phoneMobile,
				String phonePrivate, OffsetDateTime anonymizedAt) {
		}
		M m = jdbc.sql("""
				SELECT number, first_name, last_name, company, email, phone_mobile, phone_private, anonymized_at
				FROM member WHERE id = ?""")
			.param(id)
			.query(M.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("member"));
		if (m.anonymizedAt() != null) {
			throw ApiException.conflict("error.member.alreadyAnonymized");
		}
		// Children who point to this member as guardian keep the contact as their own data.
		jdbc.sql("""
				UPDATE guardian SET linked_member_id = NULL, name = ?, email = coalesce(email, ?), phone = coalesce(phone, ?)
				WHERE linked_member_id = ?""")
			.params(fullName(m.firstName(), m.lastName(), m.company()), m.email(),
					m.phoneMobile() != null ? m.phoneMobile() : m.phonePrivate(), id)
			.update();
		households.remove(id);
		// Drafts addressed to the member are removed; issued invoices stay.
		jdbc.sql("DELETE FROM invoice WHERE status = 'DRAFT' AND recipient_member_id = ?").param(id).update();
		long invoices = jdbc.sql("""
				SELECT count(*) FROM invoice i WHERE i.status <> 'DRAFT'
				  AND (i.recipient_member_id = ? OR EXISTS (SELECT 1 FROM invoice_member im
				                                           WHERE im.invoice_id = i.id AND im.member_id = ?))""")
			.params(id, id)
			.query(Long.class)
			.single();
		boolean anonymize = invoices > 0;
		if (anonymize) {
			LocalDate today = LocalDate.now(clock);
			jdbc.sql("""
					UPDATE member SET external_id = NULL, salutation = NULL, title = NULL, first_name = NULL,
					    last_name = NULL, company = NULL, street = NULL, address_extra = NULL, postal_code = NULL,
					    city = NULL, country = NULL, nationality = NULL, phone_private = NULL, phone_mobile = NULL,
					    phone_business = NULL, fax = NULL, email = NULL, email_alt = NULL, gender = NULL,
					    birth_date = NULL, civil_status = NULL, remarks = NULL, website = NULL, iban = NULL, bic = NULL,
					    account_holder = NULL, user_id = NULL, status = 'LEFT', exit_date = coalesce(exit_date, ?),
					    anonymized_at = ?, updated_at = now()
					WHERE id = ?""")
				.params(today, OffsetDateTime.now(clock).withOffsetSameInstant(ZoneOffset.UTC), id)
				.update();
			jdbc.sql("DELETE FROM guardian WHERE member_id = ?").param(id).update();
			jdbc.sql("DELETE FROM custom_field_value WHERE member_id = ?").param(id).update();
			jdbc.sql("DELETE FROM group_membership WHERE member_id = ? AND valid_from > ?").params(id, today).update();
			jdbc.sql("UPDATE group_membership SET valid_to = ? WHERE member_id = ? AND (valid_to IS NULL OR valid_to > ?)")
				.params(today, id, today)
				.update();
		}
		else {
			jdbc.sql("DELETE FROM member WHERE id = ?").param(id).update();
		}
		audit.record(Audit.MEMBER_DELETED, "Mitglied " + m.number(), Map.of("anonymized", anonymize));
		return new Result(!anonymize, anonymize);
	}

	private static String fullName(String first, String last, String company) {
		String name = ((first == null ? "" : first.trim()) + " " + (last == null ? "" : last.trim())).trim();
		return name.isEmpty() ? company : name;
	}

}
