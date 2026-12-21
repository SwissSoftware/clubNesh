package ch.clubnesh.member;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Member list with search and filters (spec member-management, "Mitglieder suchen und filtern"). Members who left are
 * hidden unless the status filter asks for them.
 */
@Service
@Transactional(readOnly = true)
public class MemberSearch {

	private final JdbcClient jdbc;
	private final Clock clock;

	MemberSearch(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/**
	 * Filters; all optional. {@code customFields} maps a field name to the exact value. {@code missingEmail}: only
	 * members without e-mail whose first guardian (or his linked member) has none either.
	 */
	public record Filter(String q, String status, UUID groupId, UUID functionId, Integer birthYear, UUID householdId,
			Map<String, String> customFields, boolean missingEmail) {

		public static Filter none() {
			return new Filter(null, null, null, null, null, null, Map.of(), false);
		}

	}

	public record MemberRow(UUID id, long number, String displayName, String firstName, String lastName, String company,
			String status, LocalDate birthDate, String email, String phoneMobile, String postalCode, String city,
			String groups, UUID householdId) {
	}

	public List<MemberRow> search(Filter f) {
		LocalDate today = LocalDate.now(clock);
		var where = new ArrayList<String>();
		var params = new ArrayList<Object>();
		params.add(today);
		if (f.status() == null || f.status().isBlank()) {
			where.add("m.status <> 'LEFT'");
		}
		else if (!f.status().equals("ALL")) {
			where.add("m.status = ?");
			params.add(f.status());
		}
		if (f.q() != null && !f.q().isBlank()) {
			String like = "%" + f.q().trim().toLowerCase(java.util.Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
			where.add("""
					(lower(coalesce(m.first_name, '') || ' ' || coalesce(m.last_name, '') || ' ' || coalesce(m.company, ''))
					    LIKE ? OR m.number::text = ?)""");
			params.add(like);
			params.add(f.q().trim());
		}
		if (f.groupId() != null) {
			where.add("""
					EXISTS (SELECT 1 FROM group_membership gm WHERE gm.member_id = m.id AND gm.group_id = ?
					    AND gm.valid_from <= ? AND (gm.valid_to IS NULL OR gm.valid_to >= ?))""");
			params.add(f.groupId());
			params.add(today);
			params.add(today);
		}
		if (f.functionId() != null) {
			where.add("""
					EXISTS (SELECT 1 FROM group_membership gm WHERE gm.member_id = m.id AND gm.function_id = ?
					    AND gm.valid_from <= ? AND (gm.valid_to IS NULL OR gm.valid_to >= ?))""");
			params.add(f.functionId());
			params.add(today);
			params.add(today);
		}
		if (f.birthYear() != null) {
			where.add("extract(year FROM m.birth_date) = ?");
			params.add(f.birthYear());
		}
		if (f.householdId() != null) {
			where.add(householdFilter());
			params.add(f.householdId());
		}
		if (f.missingEmail()) {
			where.add(missingEmailFilter());
		}
		if (f.customFields() != null) {
			for (var e : f.customFields().entrySet()) {
				where.add("""
						EXISTS (SELECT 1 FROM custom_field_value v JOIN custom_field cf ON cf.id = v.field_id
						    WHERE v.member_id = m.id AND lower(cf.name) = lower(?) AND v.value = ?)""");
				params.add(e.getKey());
				params.add(e.getValue());
			}
		}
		String sql = """
				SELECT m.id, m.number, m.first_name, m.last_name, m.company, m.status, m.birth_date, m.email,
				       m.phone_mobile, m.postal_code, m.city,
				       (SELECT string_agg(g.name || coalesce(' (' || f.name || ')', ''), ', ' ORDER BY g.name)
				        FROM group_membership gm JOIN training_group g ON g.id = gm.group_id
				        LEFT JOIN group_function f ON f.id = gm.function_id
				        WHERE gm.member_id = m.id AND (gm.valid_to IS NULL OR gm.valid_to >= ?)) AS groups,
				       %s AS household_id
				FROM member m %s
				ORDER BY lower(coalesce(nullif(m.last_name, ''), m.company)), lower(m.first_name), m.number"""
			.formatted(householdColumn(), where.isEmpty() ? "" : "WHERE " + String.join(" AND ", where));
		return jdbc.sql(sql)
			.params(params)
			.query((rs, n) -> new MemberRow(rs.getObject("id", UUID.class), rs.getLong("number"),
					MemberService.displayName(rs.getString("first_name"), rs.getString("last_name"),
							rs.getString("company")),
					rs.getString("first_name"), rs.getString("last_name"), rs.getString("company"),
					rs.getString("status"), rs.getObject("birth_date", LocalDate.class), rs.getString("email"),
					rs.getString("phone_mobile"), rs.getString("postal_code"), rs.getString("city"),
					rs.getString("groups"), rs.getObject("household_id", UUID.class)))
			.list();
	}

	/**
	 * No own e-mail and no e-mail at the first guardian, neither his own nor that of his linked member. Like the
	 * invoice to a child, but for every member with a guardian; {@code email_alt} does not count.
	 */
	private static String missingEmailFilter() {
		return """
				coalesce(btrim(m.email), '') = ''
				AND NOT EXISTS (SELECT 1 FROM guardian g LEFT JOIN member lm ON lm.id = g.linked_member_id
				    WHERE g.member_id = m.id
				      AND g.position = (SELECT min(g2.position) FROM guardian g2 WHERE g2.member_id = m.id)
				      AND (coalesce(btrim(g.email), '') <> '' OR coalesce(btrim(lm.email), '') <> ''))""";
	}

	private static String householdColumn() {
		return "(SELECT hm.household_id FROM household_member hm WHERE hm.member_id = m.id)";
	}

	private static String householdFilter() {
		return "EXISTS (SELECT 1 FROM household_member hm WHERE hm.member_id = m.id AND hm.household_id = ?)";
	}

}
