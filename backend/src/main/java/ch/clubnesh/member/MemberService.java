package ch.clubnesh.member;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Counters;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.member.CustomFieldService.CustomField;
import ch.clubnesh.member.MemberData.GroupMembership;
import ch.clubnesh.member.MemberData.Guardian;

/** Members of the current club (spec member-management). */
@Service
@Transactional
public class MemberService {

	static final Set<String> GENDERS = Set.of("FEMALE", "MALE", "OTHER");
	static final Set<String> STATUSES = Set.of("ACTIVE", "PASSIVE", "LEFT");
	static final Set<String> SHIPPINGS = Set.of("EMAIL", "POST");

	/** Columns written from {@link MemberData}, in the order of {@link #values}. */
	static final List<String> COLUMNS = List.of("external_id", "salutation", "title", "first_name", "last_name",
			"company", "street", "address_extra", "postal_code", "city", "country", "nationality", "phone_private",
			"phone_mobile", "phone_business", "fax", "email", "email_alt", "gender", "birth_date", "civil_status",
			"entry_date", "exit_date", "status", "remarks", "website", "never_remind", "shipping", "iban", "bic",
			"account_holder");

	/** An existing member found by {@link #findSamePerson}. */
	public record SamePerson(UUID id, long number, String displayName, LocalDate birthDate, String status) {
	}

	private final JdbcClient jdbc;
	private final Counters counters;
	private final CustomFieldService customFields;
	private final ApplicationEventPublisher events;
	private final Clock clock;

	MemberService(JdbcClient jdbc, Counters counters, CustomFieldService customFields,
			ApplicationEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.counters = counters;
		this.customFields = customFields;
		this.events = events;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public MemberData get(UUID id) {
		Map<String, Object> row = jdbc.sql("SELECT * FROM member WHERE id = ?").param(id)
			.query((rs, n) -> {
				var map = new HashMap<String, Object>();
				for (int c = 1; c <= rs.getMetaData().getColumnCount(); c++) {
					map.put(rs.getMetaData().getColumnName(c), rs.getObject(c));
				}
				return map;
			})
			.optional()
			.orElseThrow(() -> ApiException.notFound("member"));
		return toData(row, guardians(id), customValues(id), groups(id), household(id));
	}

	public MemberData create(MemberData data) {
		MemberData m = validate(data);
		long number = counters.take(Counters.MEMBER);
		UUID id;
		try {
			id = jdbc.sql("INSERT INTO member (club_id, number, " + String.join(", ", COLUMNS) + ") VALUES (?, ?, "
					+ "?, ".repeat(COLUMNS.size() - 1) + "?) RETURNING id")
				.params(concat(List.of(TenantContext.require(), number), values(m)))
				.query(UUID.class)
				.single();
		}
		catch (DuplicateKeyException e) {
			throw ApiException.validation("externalId", "error.member.externalIdTaken");
		}
		saveGuardians(id, m.guardians());
		saveCustomFields(id, m.customFields());
		if ("LEFT".equals(m.status())) {
			endMemberships(id, m.exitDate());
		}
		events.publishEvent(new MemberChanged(id, true, true));
		return get(id);
	}

	/**
	 * The member who may be the same person: same first and last name (ignoring case) and the same birth date, or none
	 * on either side. The same birth date wins, then the lowest number. Anonymized members are ignored.
	 */
	@Transactional(readOnly = true)
	public Optional<SamePerson> findSamePerson(String firstName, String lastName, LocalDate birthDate) {
		return jdbc.sql("""
				SELECT id, number, first_name, last_name, company, birth_date, status FROM member
				WHERE anonymized_at IS NULL
				  AND lower(trim(first_name)) = lower(:first) AND lower(trim(last_name)) = lower(:last)
				  AND (birth_date IS NULL OR CAST(:birth AS date) IS NULL OR birth_date = CAST(:birth AS date))
				ORDER BY coalesce(birth_date = CAST(:birth AS date), false) DESC, number LIMIT 1""")
			.param("first", firstName.trim())
			.param("last", lastName.trim())
			.param("birth", birthDate)
			.query((rs, n) -> new SamePerson(rs.getObject("id", UUID.class), rs.getLong("number"),
					displayName(rs.getString("first_name"), rs.getString("last_name"), rs.getString("company")),
					rs.getObject("birth_date", LocalDate.class), rs.getString("status")))
			.optional();
	}

	public MemberData update(UUID id, MemberData data) {
		MemberData before = get(id);
		MemberData m = validate(data);
		jdbc.sql("UPDATE member SET " + String.join(" = ?, ", COLUMNS) + " = ?, updated_at = now() WHERE id = ?")
			.params(concat(values(m), List.of(id)))
			.update();
		saveGuardians(id, m.guardians());
		saveCustomFields(id, m.customFields());
		if ("LEFT".equals(m.status())) {
			endMemberships(id, m.exitDate());
		}
		boolean moved = !Objects.equals(normalizeBlank(before.street()), normalizeBlank(m.street()))
				|| !Objects.equals(normalizeBlank(before.postalCode()), normalizeBlank(m.postalCode()));
		events.publishEvent(new MemberChanged(id, false, moved));
		return get(id);
	}

	/**
	 * Ends all group memberships at the exit date (inclusive): from the day after, the member is in no group. Future
	 * memberships starting after the exit are removed.
	 */
	void endMemberships(UUID memberId, LocalDate exitDate) {
		jdbc.sql("DELETE FROM group_membership WHERE member_id = ? AND valid_from > ?").params(memberId, exitDate).update();
		jdbc.sql("""
				UPDATE group_membership SET valid_to = ?
				WHERE member_id = ? AND (valid_to IS NULL OR valid_to > ?)""")
			.params(exitDate, memberId, exitDate)
			.update();
	}

	static MemberData validate(MemberData m) {
		var error = ApiException.validation();
		if (isBlank(m.lastName()) && isBlank(m.company())) {
			error.field("lastName", "error.member.nameOrCompany");
			error.field("company", "error.member.nameOrCompany");
		}
		String status = m.status() == null ? "ACTIVE" : m.status();
		if (!STATUSES.contains(status)) {
			error.field("status", "error.member.status");
		}
		if ("LEFT".equals(status) && m.exitDate() == null) {
			error.field("exitDate", "error.member.exitDate");
		}
		if (m.gender() != null && !m.gender().isBlank() && !GENDERS.contains(m.gender())) {
			error.field("gender", "error.member.gender");
		}
		String shipping = m.shipping() == null || m.shipping().isBlank() ? "EMAIL" : m.shipping();
		if (!SHIPPINGS.contains(shipping)) {
			error.field("shipping", "error.member.shipping");
		}
		if ("EMAIL".equals(shipping) && !isBlank(m.email()) && !m.email().contains("@")) {
			error.field("email", "error.users.email");
		}
		var guardians = m.guardians() == null ? List.<Guardian>of() : m.guardians();
		if (guardians.size() > 2) {
			error.field("guardians", "error.member.tooManyGuardians");
		}
		for (int i = 0; i < guardians.size(); i++) {
			var g = guardians.get(i);
			if (g.linkedMemberId() == null && isBlank(g.name())) {
				error.field("guardians[" + i + "].name", "error.member.guardianName");
			}
			if (g.linkedMemberId() != null && g.linkedMemberId().equals(m.id())) {
				error.field("guardians[" + i + "].linkedMemberId", "error.member.guardianSelf");
			}
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		return new MemberData(m.id(), null, trim(m.externalId()), null, trim(m.salutation()), trim(m.title()),
				trim(m.firstName()), trim(m.lastName()), trim(m.company()), trim(m.street()), trim(m.addressExtra()),
				trim(m.postalCode()), trim(m.city()), trim(m.country()), trim(m.nationality()), trim(m.phonePrivate()),
				trim(m.phoneMobile()), trim(m.phoneBusiness()), trim(m.fax()), trim(m.email()), trim(m.emailAlt()),
				isBlank(m.gender()) ? null : m.gender(), m.birthDate(), trim(m.civilStatus()), m.entryDate(),
				m.exitDate(), status, trim(m.remarks()), trim(m.website()), m.neverRemind(), shipping, trim(m.iban()),
				trim(m.bic()), trim(m.accountHolder()), guardians,
				m.customFields() == null ? Map.of() : m.customFields(), List.of(), null);
	}

	static List<Object> values(MemberData m) {
		var v = new ArrayList<Object>();
		v.add(m.externalId());
		v.add(m.salutation());
		v.add(m.title());
		v.add(m.firstName());
		v.add(m.lastName());
		v.add(m.company());
		v.add(m.street());
		v.add(m.addressExtra());
		v.add(m.postalCode());
		v.add(m.city());
		v.add(m.country());
		v.add(m.nationality());
		v.add(m.phonePrivate());
		v.add(m.phoneMobile());
		v.add(m.phoneBusiness());
		v.add(m.fax());
		v.add(m.email());
		v.add(m.emailAlt());
		v.add(m.gender());
		v.add(m.birthDate());
		v.add(m.civilStatus());
		v.add(m.entryDate());
		v.add(m.exitDate());
		v.add(m.status());
		v.add(m.remarks());
		v.add(m.website());
		v.add(m.neverRemind());
		v.add(m.shipping());
		v.add(m.iban());
		v.add(m.bic());
		v.add(m.accountHolder());
		return v;
	}

	private void saveGuardians(UUID memberId, List<Guardian> guardians) {
		jdbc.sql("DELETE FROM guardian WHERE member_id = ?").param(memberId).update();
		for (int i = 0; i < guardians.size(); i++) {
			var g = guardians.get(i);
			boolean linked = g.linkedMemberId() != null;
			try {
				jdbc.sql("""
						INSERT INTO guardian (club_id, member_id, position, relation, linked_member_id, name, email, phone,
						    street, postal_code, city) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
					.params(TenantContext.require(), memberId, i + 1, trim(g.relation()), g.linkedMemberId(),
							linked ? null : trim(g.name()), linked ? null : trim(g.email()), linked ? null : trim(g.phone()),
							linked ? null : trim(g.street()), linked ? null : trim(g.postalCode()),
							linked ? null : trim(g.city()))
					.update();
			}
			catch (org.springframework.dao.DataIntegrityViolationException e) {
				throw ApiException.validation("guardians[" + i + "].linkedMemberId", "error.member.guardianUnknown");
			}
		}
	}

	private void saveCustomFields(UUID memberId, Map<String, String> values) {
		jdbc.sql("DELETE FROM custom_field_value WHERE member_id = ?").param(memberId).update();
		if (values.isEmpty()) {
			return;
		}
		Map<String, CustomField> byName = new HashMap<>();
		customFields.list().forEach(f -> byName.put(f.name(), f));
		for (var entry : values.entrySet()) {
			CustomField field = byName.get(entry.getKey());
			if (field == null) {
				throw ApiException.validation("customFields." + entry.getKey(), "error.customField.unknown");
			}
			String value = CustomFieldService.normalize(field, entry.getValue());
			if (value != null) {
				jdbc.sql("INSERT INTO custom_field_value (club_id, member_id, field_id, value) VALUES (?, ?, ?, ?)")
					.params(TenantContext.require(), memberId, field.id(), value)
					.update();
			}
		}
	}

	private List<Guardian> guardians(UUID memberId) {
		// A linked guardian shows the member's current data.
		return jdbc.sql("""
				SELECT g.relation, g.linked_member_id,
				       coalesce(nullif(trim(coalesce(l.first_name, '') || ' ' || coalesce(l.last_name, '')), ''), g.name) AS name,
				       coalesce(l.email, g.email) AS email,
				       coalesce(l.phone_mobile, l.phone_private, g.phone) AS phone,
				       coalesce(l.street, g.street) AS street, coalesce(l.postal_code, g.postal_code) AS postal_code,
				       coalesce(l.city, g.city) AS city
				FROM guardian g LEFT JOIN member l ON l.id = g.linked_member_id
				WHERE g.member_id = ? ORDER BY g.position""")
			.param(memberId)
			.query(Guardian.class)
			.list();
	}

	private Map<String, String> customValues(UUID memberId) {
		var values = new LinkedHashMap<String, String>();
		jdbc.sql("""
				SELECT f.name, v.value FROM custom_field_value v JOIN custom_field f ON f.id = v.field_id
				WHERE v.member_id = ? ORDER BY f.position, f.name""")
			.param(memberId)
			.query((rs, n) -> values.put(rs.getString(1), rs.getString(2)))
			.list();
		return values;
	}

	private List<GroupMembership> groups(UUID memberId) {
		return jdbc.sql("""
				SELECT g.id AS group_id, g.name AS "group", f.name AS function, coalesce(f.is_leader, false) AS leader,
				       m.valid_from, m.valid_to
				FROM group_membership m JOIN training_group g ON g.id = m.group_id
				LEFT JOIN group_function f ON f.id = m.function_id
				WHERE m.member_id = ? AND (m.valid_to IS NULL OR m.valid_to >= ?)
				ORDER BY g.name""")
			.params(memberId, LocalDate.now(clock))
			.query(GroupMembership.class)
			.list();
	}

	private UUID household(UUID memberId) {
		return jdbc.sql("SELECT household_id FROM household_member WHERE member_id = ?").param(memberId)
			.query(UUID.class).optional().orElse(null);
	}

	static MemberData toData(Map<String, Object> r, List<Guardian> guardians, Map<String, String> custom,
			List<GroupMembership> groups, UUID household) {
		String display = displayName((String) r.get("first_name"), (String) r.get("last_name"), (String) r.get("company"));
		return new MemberData((UUID) r.get("id"), ((Number) r.get("number")).longValue(), (String) r.get("external_id"),
				display, (String) r.get("salutation"), (String) r.get("title"), (String) r.get("first_name"),
				(String) r.get("last_name"), (String) r.get("company"), (String) r.get("street"),
				(String) r.get("address_extra"), (String) r.get("postal_code"), (String) r.get("city"),
				(String) r.get("country"), (String) r.get("nationality"), (String) r.get("phone_private"),
				(String) r.get("phone_mobile"), (String) r.get("phone_business"), (String) r.get("fax"),
				(String) r.get("email"), (String) r.get("email_alt"), (String) r.get("gender"), date(r.get("birth_date")),
				(String) r.get("civil_status"), date(r.get("entry_date")), date(r.get("exit_date")),
				(String) r.get("status"), (String) r.get("remarks"), (String) r.get("website"),
				(Boolean) r.get("never_remind"), (String) r.get("shipping"), (String) r.get("iban"),
				(String) r.get("bic"), (String) r.get("account_holder"), guardians, custom, groups, household);
	}

	/** "Nachname Vorname", or the company for members without last name (scenario "Sponsor als Firma"). */
	public static String displayName(String first, String last, String company) {
		if (isBlank(last)) {
			return company == null ? "" : company;
		}
		return isBlank(first) ? last : last + " " + first;
	}

	private static LocalDate date(Object value) {
		return value == null ? null : value instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) value;
	}

	private static List<Object> concat(List<?> a, List<?> b) {
		var all = new ArrayList<Object>(a);
		all.addAll(b);
		return all;
	}

	static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	private static String trim(String s) {
		return isBlank(s) ? null : s.trim();
	}

	private static String normalizeBlank(String s) {
		return isBlank(s) ? null : s.trim().toLowerCase(java.util.Locale.ROOT);
	}

}
