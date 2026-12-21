package ch.clubnesh.member;

import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;

/**
 * Households (spec member-management, design decision 12). Members at the same address (normalized street and postal
 * code) with the same last name are merged automatically; with a different last name they become a suggestion. Manual
 * separations are stored and respected. Detection runs after every address change and after each import.
 */
@Service
@Transactional
public class HouseholdService {

	private static final ThreadLocal<Set<UUID>> BATCH = new ThreadLocal<>();

	private final JdbcClient jdbc;
	private final Clock clock;

	HouseholdService(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- detection

	/** Address key: lower case, umlauts unified, "str." as "strasse", without blanks and punctuation, plus PLZ. */
	public static String addressKey(String street, String postalCode) {
		if (street == null || street.isBlank() || postalCode == null || postalCode.isBlank()) {
			return null;
		}
		String s = street.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue")
			.replace("ß", "ss");
		s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
		s = s.replaceAll("str\\.?(?=\\s|\\d|$)", "strasse").replaceAll("[^a-z0-9]", "");
		return s + "|" + postalCode.trim();
	}

	static String surnameKey(String lastName) {
		return lastName == null ? "" : Normalizer.normalize(lastName.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
	}

	/**
	 * Runs {@code work} (e.g. an import) and detection once at its end instead of after every single change. Members
	 * whose address changed inside are checked for moving out.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public <T> T batch(Supplier<T> work) {
		if (BATCH.get() != null) {
			return work.get();
		}
		BATCH.set(new HashSet<>());
		try {
			T result = work.get();
			detect(BATCH.get());
			return result;
		}
		finally {
			BATCH.remove();
		}
	}

	@EventListener
	@Transactional(propagation = Propagation.MANDATORY)
	public void onMemberChanged(MemberChanged event) {
		Set<UUID> batch = BATCH.get();
		if (batch != null) {
			if (event.addressChanged() && !event.created()) {
				batch.add(event.memberId());
			}
			return;
		}
		if (event.addressChanged()) {
			detect(event.created() ? Set.of() : Set.of(event.memberId()));
		}
	}

	private record Person(UUID id, String lastName, String key) {
	}

	/** Full detection for the club. {@code moved}: members whose address changed (moving out of their household). */
	public void detect(Set<UUID> moved) {
		Map<UUID, Person> people = new LinkedHashMap<>();
		jdbc.sql("""
				SELECT id, last_name, street, postal_code FROM member
				WHERE status <> 'LEFT' AND anonymized_at IS NULL ORDER BY number""")
			.query((rs, n) -> people.put(rs.getObject(1, UUID.class), new Person(rs.getObject(1, UUID.class),
					rs.getString(2), addressKey(rs.getString(3), rs.getString(4)))))
			.list();
		Map<UUID, UUID> householdOf = new HashMap<>();
		jdbc.sql("SELECT member_id, household_id FROM household_member")
			.query((rs, n) -> householdOf.put(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
			.list();
		Map<UUID, String> householdKey = new LinkedHashMap<>();
		jdbc.sql("SELECT id, address_key FROM household ORDER BY created_at, id")
			.query((rs, n) -> householdKey.put(rs.getObject(1, UUID.class), rs.getString(2)))
			.list();
		Set<String> excluded = new HashSet<>(jdbc.sql("SELECT member_a || '|' || member_b FROM household_exclusion")
			.query(String.class).list());

		// 1. Moved members leave their household.
		for (UUID id : moved) {
			UUID household = householdOf.get(id);
			Person p = people.get(id);
			if (household != null && (p == null || !Objects.equals(p.key(), householdKey.get(household)))) {
				removeMember(household, id);
				householdOf.remove(id);
				jdbc.sql("INSERT INTO household_notice (club_id, member_id, kind) VALUES (?, ?, 'MOVED_OUT')")
					.params(TenantContext.require(), id)
					.update();
				dissolveIfSmall(household, householdOf);
			}
		}

		// 2. Same address and same last name: one household.
		Map<String, Map<String, List<Person>>> byKey = new LinkedHashMap<>();
		for (Person p : people.values()) {
			if (p.key() != null && !surnameKey(p.lastName()).isEmpty()) {
				byKey.computeIfAbsent(p.key(), k -> new LinkedHashMap<>())
					.computeIfAbsent(surnameKey(p.lastName()), k -> new ArrayList<>())
					.add(p);
			}
		}
		for (var entry : byKey.entrySet()) {
			for (List<Person> family : entry.getValue().values()) {
				if (family.size() < 2) {
					continue;
				}
				UUID target = family.stream().map(p -> householdOf.get(p.id())).filter(Objects::nonNull)
					.filter(h -> entry.getKey().equals(householdKey.get(h))).findFirst().orElse(null);
				List<UUID> members = new ArrayList<>();
				if (target != null) {
					householdOf.forEach((m, h) -> {
						if (h.equals(target)) {
							members.add(m);
						}
					});
				}
				List<UUID> toAdd = new ArrayList<>();
				for (Person p : family) {
					if (householdOf.containsKey(p.id())) {
						continue;
					}
					var together = new ArrayList<>(members);
					together.addAll(toAdd);
					if (together.stream().noneMatch(o -> excluded.contains(pair(o, p.id())))) {
						toAdd.add(p.id());
					}
				}
				if (target == null && toAdd.size() < 2) {
					continue;
				}
				UUID household = target != null ? target : createHousehold(entry.getKey(), householdKey);
				for (UUID m : toAdd) {
					addMember(household, m, false);
					householdOf.put(m, household);
				}
			}
		}

		// 3. Same address, different last name: suggestions.
		Set<String> suggested = new HashSet<>(jdbc.sql("SELECT member_a || '|' || member_b FROM household_suggestion")
			.query(String.class).list());
		Set<String> valid = new HashSet<>();
		for (var entry : byKey.entrySet()) {
			List<Person> all = entry.getValue().values().stream().flatMap(List::stream).toList();
			for (int i = 0; i < all.size(); i++) {
				for (int j = i + 1; j < all.size(); j++) {
					Person a = all.get(i);
					Person b = all.get(j);
					UUID ha = householdOf.get(a.id());
					if (surnameKey(a.lastName()).equals(surnameKey(b.lastName()))
							|| (ha != null && ha.equals(householdOf.get(b.id())))) {
						continue;
					}
					String key = pair(a.id(), b.id());
					if (excluded.contains(key)) {
						continue;
					}
					valid.add(key);
					if (!suggested.contains(key)) {
						UUID[] p = ordered(a.id(), b.id());
						jdbc.sql("INSERT INTO household_suggestion (club_id, member_a, member_b) VALUES (?, ?, ?)")
							.params(TenantContext.require(), p[0], p[1])
							.update();
					}
				}
			}
		}
		for (String stale : suggested) {
			if (!valid.contains(stale)) {
				String[] p = stale.split("\\|");
				jdbc.sql("DELETE FROM household_suggestion WHERE member_a = ?::uuid AND member_b = ?::uuid")
					.params(p[0], p[1])
					.update();
			}
		}
	}

	// ---------------------------------------------------------------- manual decisions

	/** Confirms a suggestion: both members end up in one household. */
	public void confirmSuggestion(UUID suggestionId) {
		UUID[] pair = suggestion(suggestionId);
		jdbc.sql("DELETE FROM household_suggestion WHERE id = ?").param(suggestionId).update();
		joinTogether(pair[0], pair[1]);
	}

	/** Rejects a suggestion: the two members are never suggested or merged again. */
	public void rejectSuggestion(UUID suggestionId) {
		UUID[] pair = suggestion(suggestionId);
		jdbc.sql("DELETE FROM household_suggestion WHERE id = ?").param(suggestionId).update();
		exclude(pair[0], pair[1]);
	}

	/** Adds a member to a household by hand; earlier separations between them are lifted. */
	public void addManually(UUID householdId, UUID memberId) {
		requireHousehold(householdId);
		UUID old = householdOfMember(memberId);
		if (householdId.equals(old)) {
			return;
		}
		if (old != null) {
			removeMember(old, memberId);
			dissolveIfSmall(old, null);
		}
		for (UUID other : members(householdId)) {
			UUID[] p = ordered(other, memberId);
			jdbc.sql("DELETE FROM household_exclusion WHERE member_a = ? AND member_b = ?").params(p[0], p[1]).update();
		}
		addMember(householdId, memberId, true);
	}

	/** Separates a member from the household; the separation survives later detections and imports. */
	public void separate(UUID householdId, UUID memberId) {
		List<UUID> members = members(householdId);
		if (!members.contains(memberId)) {
			throw ApiException.notFound("household");
		}
		for (UUID other : members) {
			if (!other.equals(memberId)) {
				exclude(other, memberId);
			}
		}
		removeMember(householdId, memberId);
		dissolveIfSmall(householdId, null);
	}

	/** Creates a household of the given members by hand. */
	public UUID create(List<UUID> memberIds) {
		if (memberIds == null || memberIds.size() < 2) {
			throw ApiException.validation("memberIds", "error.household.twoMembers");
		}
		UUID first = memberIds.getFirst();
		for (UUID other : memberIds.subList(1, memberIds.size())) {
			joinTogether(first, other);
		}
		return householdOfMember(first);
	}

	public void setRecipient(UUID householdId, UUID memberId) {
		requireHousehold(householdId);
		if (memberId != null && !members(householdId).contains(memberId)) {
			throw ApiException.validation("memberId", "error.household.recipient");
		}
		jdbc.sql("UPDATE household SET recipient_member_id = ? WHERE id = ?").params(memberId, householdId).update();
	}

	public void dismissNotice(UUID noticeId) {
		if (jdbc.sql("DELETE FROM household_notice WHERE id = ?").param(noticeId).update() == 0) {
			throw ApiException.notFound("notice");
		}
	}

	// ---------------------------------------------------------------- reading

	public record HouseholdMember(UUID id, String displayName, LocalDate birthDate, String email, boolean manual) {
	}

	/**
	 * A household. {@code recipientHasEmail} is false if the invoice recipient has no e-mail; then
	 * {@code suggestedRecipientId} names the oldest adult with e-mail, if there is one.
	 */
	public record Household(UUID id, String street, String postalCode, String city, UUID recipientId,
			boolean recipientChosen, List<HouseholdMember> members, boolean recipientHasEmail,
			UUID suggestedRecipientId) {
	}

	public record Suggestion(UUID id, HouseholdMember memberA, HouseholdMember memberB, String street,
			String postalCode, String city) {
	}

	public record Notice(UUID id, UUID memberId, String displayName, String kind, java.time.OffsetDateTime createdAt) {
	}

	public record Overview(List<Household> households, List<Suggestion> suggestions, List<Notice> notices) {
	}

	@Transactional(readOnly = true)
	public Overview overview() {
		record Row(UUID household, UUID recipient, UUID memberId, String firstName, String lastName, String company,
				LocalDate birthDate, String email, boolean manual, String street, String postalCode, String city) {
		}
		var rows = jdbc.sql("""
				SELECT h.id AS household, h.recipient_member_id AS recipient, m.id AS member_id, m.first_name, m.last_name,
				       m.company, m.birth_date, m.email, hm.manual, m.street, m.postal_code, m.city
				FROM household h JOIN household_member hm ON hm.household_id = h.id JOIN member m ON m.id = hm.member_id
				ORDER BY h.created_at, h.id, m.birth_date NULLS LAST, m.number""")
			.query(Row.class)
			.list();
		Map<UUID, List<Row>> byHousehold = new LinkedHashMap<>();
		rows.forEach(r -> byHousehold.computeIfAbsent(r.household(), k -> new ArrayList<>()).add(r));
		var households = new ArrayList<Household>();
		byHousehold.forEach((id, list) -> {
			var members = list.stream()
				.map(r -> new HouseholdMember(r.memberId(), MemberService.displayName(r.firstName(), r.lastName(),
						r.company()), r.birthDate(), r.email(), r.manual()))
				.toList();
			Row first = list.getFirst();
			UUID chosen = first.recipient();
			LocalDate today = LocalDate.now(clock);
			UUID fallback = defaultRecipient(members, today);
			UUID recipient = chosen != null ? chosen : fallback;
			boolean recipientHasEmail = members.stream().anyMatch(m -> m.id().equals(recipient) && hasEmail(m));
			UUID suggested = recipientHasEmail ? null
					: members.stream()
						.filter(m -> m.id().equals(fallback) && !m.id().equals(recipient) && hasEmail(m)
								&& adult(m, today))
						.map(HouseholdMember::id)
						.findFirst()
						.orElse(null);
			households.add(new Household(id, first.street(), first.postalCode(), first.city(), recipient,
					chosen != null, members, recipientHasEmail, suggested));
		});
		var suggestions = jdbc.sql("""
				SELECT s.id, a.id AS a_id, a.first_name AS a_first, a.last_name AS a_last, a.birth_date AS a_birth,
				       a.email AS a_email, b.id AS b_id, b.first_name AS b_first, b.last_name AS b_last,
				       b.birth_date AS b_birth, b.email AS b_email, a.street, a.postal_code, a.city
				FROM household_suggestion s JOIN member a ON a.id = s.member_a JOIN member b ON b.id = s.member_b
				ORDER BY s.created_at, s.id""")
			.query((rs, n) -> new Suggestion(rs.getObject("id", UUID.class),
					new HouseholdMember(rs.getObject("a_id", UUID.class),
							MemberService.displayName(rs.getString("a_first"), rs.getString("a_last"), null),
							rs.getObject("a_birth", LocalDate.class), rs.getString("a_email"), false),
					new HouseholdMember(rs.getObject("b_id", UUID.class),
							MemberService.displayName(rs.getString("b_first"), rs.getString("b_last"), null),
							rs.getObject("b_birth", LocalDate.class), rs.getString("b_email"), false),
					rs.getString("street"), rs.getString("postal_code"), rs.getString("city")))
			.list();
		var notices = jdbc.sql("""
				SELECT n.id, n.member_id, m.first_name, m.last_name, m.company, n.kind, n.created_at
				FROM household_notice n JOIN member m ON m.id = n.member_id ORDER BY n.created_at DESC""")
			.query((rs, n) -> new Notice(rs.getObject("id", UUID.class), rs.getObject("member_id", UUID.class),
					MemberService.displayName(rs.getString("first_name"), rs.getString("last_name"),
							rs.getString("company")),
					rs.getString("kind"), rs.getObject("created_at", java.time.OffsetDateTime.class)))
			.list();
		return new Overview(households, suggestions, notices);
	}

	/** Oldest adult with e-mail; else the oldest adult; else the first member (design decision 12). */
	public static UUID defaultRecipient(List<HouseholdMember> members, LocalDate at) {
		Comparator<HouseholdMember> oldestFirst = Comparator.comparing(HouseholdMember::birthDate,
				Comparator.nullsLast(Comparator.naturalOrder()));
		var adults = members.stream()
			.filter(m -> adult(m, at))
			.sorted(oldestFirst)
			.toList();
		return adults.stream().filter(HouseholdService::hasEmail).findFirst()
			.or(() -> adults.stream().findFirst())
			.map(HouseholdMember::id)
			.orElse(members.getFirst().id());
	}

	private static boolean adult(HouseholdMember m, LocalDate at) {
		return m.birthDate() != null && Period.between(m.birthDate(), at).getYears() >= 18;
	}

	private static boolean hasEmail(HouseholdMember m) {
		return m.email() != null && !m.email().isBlank();
	}

	// ---------------------------------------------------------------- helpers

	private void joinTogether(UUID a, UUID b) {
		UUID ha = householdOfMember(a);
		UUID hb = householdOfMember(b);
		UUID[] p = ordered(a, b);
		jdbc.sql("DELETE FROM household_exclusion WHERE member_a = ? AND member_b = ?").params(p[0], p[1]).update();
		if (ha != null && ha.equals(hb)) {
			return;
		}
		if (ha == null && hb == null) {
			String key = jdbc.sql("SELECT street, postal_code FROM member WHERE id = ?").param(a)
				.query((rs, n) -> addressKey(rs.getString(1), rs.getString(2))).single();
			UUID household = createHousehold(key == null ? "manual:" + a : key, new HashMap<>());
			addMember(household, a, true);
			addMember(household, b, true);
		}
		else if (ha != null && hb == null) {
			addMember(ha, b, true);
		}
		else if (ha == null) {
			addMember(hb, a, true);
		}
		else {
			jdbc.sql("UPDATE household_member SET household_id = ?, manual = true WHERE household_id = ?").params(ha, hb)
				.update();
			jdbc.sql("DELETE FROM household WHERE id = ?").param(hb).update();
		}
	}

	private UUID createHousehold(String key, Map<UUID, String> householdKey) {
		UUID id = jdbc.sql("INSERT INTO household (club_id, address_key) VALUES (?, ?) RETURNING id")
			.params(TenantContext.require(), key)
			.query(UUID.class)
			.single();
		householdKey.put(id, key);
		return id;
	}

	private void addMember(UUID household, UUID member, boolean manual) {
		jdbc.sql("INSERT INTO household_member (club_id, household_id, member_id, manual) VALUES (?, ?, ?, ?)")
			.params(TenantContext.require(), household, member, manual)
			.update();
	}

	/** Takes a member out of his household (deletion or anonymization); a household of one is dissolved. */
	public void remove(UUID memberId) {
		jdbc.sql("SELECT household_id FROM household_member WHERE member_id = ?").param(memberId).query(UUID.class)
			.optional()
			.ifPresent(household -> {
				removeMember(household, memberId);
				dissolveIfSmall(household, null);
			});
		jdbc.sql("DELETE FROM household_suggestion WHERE member_a = ? OR member_b = ?").params(memberId, memberId)
			.update();
	}

	private void removeMember(UUID household, UUID member) {
		jdbc.sql("DELETE FROM household_member WHERE household_id = ? AND member_id = ?").params(household, member)
			.update();
		jdbc.sql("UPDATE household SET recipient_member_id = NULL WHERE id = ? AND recipient_member_id = ?")
			.params(household, member)
			.update();
	}

	/** A household needs two members; a single one left is freed. */
	private void dissolveIfSmall(UUID household, Map<UUID, UUID> householdOf) {
		List<UUID> rest = members(household);
		if (rest.size() < 2) {
			jdbc.sql("DELETE FROM household WHERE id = ?").param(household).update();
			if (householdOf != null) {
				rest.forEach(householdOf::remove);
			}
		}
	}

	private void exclude(UUID a, UUID b) {
		UUID[] p = ordered(a, b);
		jdbc.sql("""
				INSERT INTO household_exclusion (club_id, member_a, member_b) VALUES (?, ?, ?) ON CONFLICT DO NOTHING""")
			.params(TenantContext.require(), p[0], p[1])
			.update();
		jdbc.sql("DELETE FROM household_suggestion WHERE member_a = ? AND member_b = ?").params(p[0], p[1]).update();
	}

	private List<UUID> members(UUID household) {
		return jdbc.sql("SELECT member_id FROM household_member WHERE household_id = ?").param(household)
			.query(UUID.class).list();
	}

	private UUID householdOfMember(UUID member) {
		return jdbc.sql("SELECT household_id FROM household_member WHERE member_id = ?").param(member)
			.query(UUID.class).optional().orElse(null);
	}

	private void requireHousehold(UUID id) {
		if (jdbc.sql("SELECT count(*) FROM household WHERE id = ?").param(id).query(Long.class).single() == 0) {
			throw ApiException.notFound("household");
		}
	}

	private UUID[] suggestion(UUID id) {
		return jdbc.sql("SELECT member_a, member_b FROM household_suggestion WHERE id = ?").param(id)
			.query((rs, n) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) })
			.optional()
			.orElseThrow(() -> ApiException.notFound("suggestion"));
	}

	private static UUID[] ordered(UUID a, UUID b) {
		return a.toString().compareTo(b.toString()) < 0 ? new UUID[] { a, b } : new UUID[] { b, a };
	}

	private static String pair(UUID a, UUID b) {
		UUID[] p = ordered(a, b);
		return p[0] + "|" + p[1];
	}

}
