package ch.clubnesh.billing;

import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.billing.FeeCalculator.FeeAssignment;
import ch.clubnesh.billing.FeeCalculator.Rule;
import ch.clubnesh.billing.Invoices.Recipient;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.member.MemberService;

/**
 * Who receives an invoice and at which address. Used for the drafts of a run and for the fee preview, so both resolve
 * recipient and e-mail the same way.
 */
@Component
@Transactional(readOnly = true)
public class InvoiceRecipients {

	private final JdbcClient jdbc;

	InvoiceRecipients(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	record MemberAddress(UUID id, String salutation, String firstName, String lastName, String company, String street,
			String addressExtra, String postalCode, String city, String country, String email, String shipping) {

		String name() {
			return MemberService.displayName(firstName, lastName, company);
		}

	}

	private MemberAddress address(UUID memberId) {
		return jdbc.sql("""
				SELECT id, salutation, first_name, last_name, company, street, address_extra, postal_code, city, country,
				       email, shipping FROM member WHERE id = ?""")
			.param(memberId)
			.query(MemberAddress.class)
			.optional()
			.orElseThrow(() -> ApiException.validation("memberId", "error.member.unknown"));
	}

	/** Recipient of a fee assignment: household for a package, guardian for a child, else the member. */
	Recipient forAssignment(FeeAssignment a) {
		return a.rule() == Rule.PACKAGE ? householdRecipient(a.householdId(), a.recipientMemberId())
				: a.child() ? childRecipient(a.recipientMemberId()) : memberRecipient(a.recipientMemberId());
	}

	/** The member himself; companies by their name. */
	Recipient memberRecipient(UUID memberId) {
		MemberAddress m = address(memberId);
		String person = (nz(m.firstName()) + " " + nz(m.lastName())).trim();
		String name = m.company() != null && !m.company().isBlank() && person.isEmpty() ? m.company() : person;
		String attention = m.company() != null && !m.company().isBlank() && !person.isEmpty() ? m.company() : null;
		return new Recipient("MEMBER", m.id(), null, greeting(m.salutation(), m.lastName(), m.company()),
				attention == null ? name : attention, attention == null ? null : person, m.street(), m.addressExtra(),
				m.postalCode(), m.city(), m.country(), m.email(), m.shipping());
	}

	/**
	 * A child's invoice goes to the first guardian (a linked member with his own data); without guardian to the
	 * child's address with "An die Eltern von ...".
	 */
	Recipient childRecipient(UUID childId) {
		MemberAddress child = address(childId);
		record G(UUID linkedMemberId, String relation, String name, String email, String street, String postalCode,
				String city) {
		}
		var guardian = jdbc.sql("""
				SELECT linked_member_id, relation, name, email, street, postal_code, city FROM guardian
				WHERE member_id = ? ORDER BY position LIMIT 1""")
			.param(childId)
			.query(G.class)
			.optional();
		if (guardian.isPresent() && guardian.get().linkedMemberId() != null) {
			Recipient r = memberRecipient(guardian.get().linkedMemberId());
			return new Recipient("MEMBER", childId, null, r.salutation(), r.name(), r.attention(), r.street(),
					r.addressExtra(), r.postalCode(), r.city(), r.country(), r.email(), child.shipping());
		}
		if (guardian.isPresent()) {
			G g = guardian.get();
			boolean ownAddress = g.street() != null && !g.street().isBlank() && g.city() != null;
			return new Recipient("MEMBER", childId, null, "Guten Tag " + g.name(), g.name(), null,
					ownAddress ? g.street() : child.street(), ownAddress ? null : child.addressExtra(),
					ownAddress ? g.postalCode() : child.postalCode(), ownAddress ? g.city() : child.city(),
					child.country(), g.email() != null && !g.email().isBlank() ? g.email() : child.email(),
					child.shipping());
		}
		String full = (nz(child.firstName()) + " " + nz(child.lastName())).trim();
		return new Recipient("MEMBER", childId, null, "Liebe Eltern", "An die Eltern von " + full, null,
				child.street(), child.addressExtra(), child.postalCode(), child.city(), child.country(), child.email(),
				child.shipping());
	}

	/** The household's recipient (falls back to the given member). */
	Recipient householdRecipient(UUID householdId, UUID fallbackMember) {
		UUID recipient = householdId == null ? fallbackMember
				: jdbc.sql("SELECT recipient_member_id FROM household WHERE id = ?").param(householdId)
					.query(UUID.class).optional().orElse(fallbackMember);
		Recipient r = memberRecipient(recipient == null ? fallbackMember : recipient);
		return new Recipient("HOUSEHOLD", r.memberId(), householdId, r.salutation(), r.name(), r.attention(),
				r.street(), r.addressExtra(), r.postalCode(), r.city(), r.country(), r.email(), r.shipping());
	}

	private static String greeting(String salutation, String lastName, String company) {
		String s = salutation == null ? "" : salutation.trim();
		if (lastName != null && !lastName.isBlank()) {
			if (s.equalsIgnoreCase("Frau")) {
				return "Sehr geehrte Frau " + lastName.trim();
			}
			if (s.equalsIgnoreCase("Herr")) {
				return "Sehr geehrter Herr " + lastName.trim();
			}
		}
		return "Sehr geehrte Damen und Herren";
	}

	private static String nz(String s) {
		return s == null ? "" : s.trim();
	}

}
