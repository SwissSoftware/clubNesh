package ch.clubnesh.member;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvReader;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;
import ch.clubnesh.member.CustomFieldService.CustomField;
import ch.clubnesh.member.MemberColumns.BadValue;
import ch.clubnesh.member.MemberColumns.Column;
import ch.clubnesh.member.MemberColumns.GroupRef;
import ch.clubnesh.member.MemberData.Guardian;
import ch.clubnesh.member.RemarkKeys.RemarkKey;
import ch.clubnesh.member.RemarkKeys.Target;
import tools.jackson.databind.json.JsonMapper;

/**
 * Member import with preview (spec member-management, design decision 13). The uploaded file is kept until the admin
 * confirms; confirmation analyses it again against the current data, writes only valid rows, runs household detection
 * once and keeps the result as protocol.
 */
@Service
@Transactional
public class MemberImportService {

	public enum Profile {
		CLUBDESK, CLUBNESH
	}

	public enum Action {
		NEW, CHANGED, UNCHANGED, ERROR
	}

	/** One row of the preview. {@code changes} lists the changed columns, {@code errors} column → reason. */
	public record RowResult(int line, Action action, String name, List<String> changes, Map<String, String> errors,
			String duplicateOf) {
	}

	public record Preview(UUID id, String fileName, Profile profile, String charset, String separator, int rows,
			int importable, int created, int updated, int unchanged, List<RowResult> errors,
			List<RowResult> duplicates, List<RowResult> changes) {
	}

	public record Protocol(UUID id, String fileName, Profile profile, String status, Integer created, Integer updated,
			Integer unchanged, Integer skipped, Integer errorCount, List<Object> errors, OffsetDateTime createdAt,
			OffsetDateTime confirmedAt, String userEmail) {
	}

	private static final Pattern REMARK_LINE = Pattern.compile("^\\s*([^:\\n]{1,40}?)\\s*:\\s*(.*?)\\s*$");
	private static final JsonMapper JSON = JsonMapper.builder().build();

	/** Field names of {@link MemberService#validate} as columns of the file. */
	private static final Map<String, String> FIELD_COLUMNS = Map.of("lastName", "Nachname", "company", "Firma",
			"exitDate", "Austritt", "email", "E-Mail", "status", "Status", "gender", "Geschlecht", "shipping",
			"Versandart");

	private final JdbcClient jdbc;
	private final MemberService members;
	private final CustomFieldService customFields;
	private final RemarkKeys remarkKeys;
	private final HouseholdService households;
	private final ImportGroups groups;
	private final Audit audit;
	private final Texts texts;
	private final Clock clock;

	MemberImportService(JdbcClient jdbc, MemberService members, CustomFieldService customFields, RemarkKeys remarkKeys,
			HouseholdService households, ImportGroups groups, Audit audit, Texts texts, Clock clock) {
		this.jdbc = jdbc;
		this.members = members;
		this.customFields = customFields;
		this.remarkKeys = remarkKeys;
		this.households = households;
		this.groups = groups;
		this.audit = audit;
		this.texts = texts;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- API

	public Preview upload(String fileName, byte[] content) {
		Analysis analysis = analyse(content);
		var user = CurrentUser.get();
		UUID id = jdbc.sql("""
				INSERT INTO member_import (club_id, user_id, file_name, profile, content) VALUES (?, ?, ?, ?, ?)
				RETURNING id""")
			.params(TenantContext.require(), user == null ? null : user.userId(),
					fileName == null || fileName.isBlank() ? "import.csv" : fileName, analysis.profile().name(), content)
			.query(UUID.class)
			.single();
		return preview(id, fileName, analysis);
	}

	@Transactional(readOnly = true)
	public Preview preview(UUID id) {
		var stored = pending(id);
		return preview(id, stored.fileName(), analyse(stored.content()));
	}

	/** Writes all valid rows except {@code skipLines} and returns the protocol. */
	public Protocol confirm(UUID id, Set<Integer> skipLines) {
		var stored = pending(id);
		jdbc.sql("SELECT id FROM member_import WHERE id = ? FOR UPDATE").param(id).query(UUID.class).single();
		Analysis analysis = analyse(stored.content());
		Set<Integer> skip = skipLines == null ? Set.of() : skipLines;
		LocalDate today = LocalDate.now(clock);
		int[] counts = new int[4]; // created, updated, unchanged, skipped
		var errors = new ArrayList<Map<String, Object>>();
		households.batch(() -> {
			createMissingFields(analysis.rows());
			var guardianLinks = new ArrayList<UUID>();
			for (Planned row : analysis.rows()) {
				if (row.action() == Action.ERROR) {
					errors.add(Map.of("line", row.line(), "errors", row.errors()));
					continue;
				}
				if (skip.contains(row.line())) {
					counts[3]++;
					continue;
				}
				UUID memberId;
				switch (row.action()) {
					case NEW -> {
						memberId = members.create(row.target()).id();
						counts[0]++;
					}
					case CHANGED -> {
						memberId = row.existing().id();
						members.update(memberId, row.target());
						counts[1]++;
					}
					default -> {
						counts[2]++;
						continue;
					}
				}
				if (row.groups() != null && !"LEFT".equals(row.target().status())) {
					groups.sync(memberId, row.groups(), today);
				}
				if (row.target().guardians().stream().anyMatch(g -> g.linkedMemberId() == null)) {
					guardianLinks.add(memberId);
				}
			}
			linkGuardians(guardianLinks);
			return null;
		});
		jdbc.sql("""
				UPDATE member_import SET status = 'DONE', content = NULL, created_count = ?, updated_count = ?,
				    unchanged_count = ?, skipped_count = ?, error_count = ?, errors = ?::jsonb, confirmed_at = now()
				WHERE id = ?""")
			.params(counts[0], counts[1], counts[2], counts[3], errors.size(), JSON.writeValueAsString(errors), id)
			.update();
		audit.record(Audit.MEMBER_IMPORT, stored.fileName(), Map.of("created", counts[0], "updated", counts[1],
				"unchanged", counts[2], "skipped", counts[3], "errors", errors.size()));
		return protocol(id);
	}

	public void discard(UUID id) {
		pending(id);
		jdbc.sql("DELETE FROM member_import WHERE id = ?").param(id).update();
	}

	@Transactional(readOnly = true)
	public List<Protocol> protocols() {
		return jdbc.sql(PROTOCOL + " WHERE i.status = 'DONE' ORDER BY i.confirmed_at DESC").query(PROTOCOL_ROW).list();
	}

	@Transactional(readOnly = true)
	public Protocol protocol(UUID id) {
		return jdbc.sql(PROTOCOL + " WHERE i.id = ?").param(id).query(PROTOCOL_ROW).optional()
			.orElseThrow(() -> ApiException.notFound("import"));
	}

	private static final String PROTOCOL = """
			SELECT i.id, i.file_name, i.profile, i.status, i.created_count AS created, i.updated_count AS updated,
			       i.unchanged_count AS unchanged, i.skipped_count AS skipped, i.error_count, i.errors::text AS errors,
			       i.created_at, i.confirmed_at, u.email AS user_email
			FROM member_import i LEFT JOIN app_user u ON u.id = i.user_id""";

	@SuppressWarnings("unchecked")
	private static final org.springframework.jdbc.core.RowMapper<Protocol> PROTOCOL_ROW = (rs, n) -> new Protocol(
			rs.getObject("id", UUID.class), rs.getString("file_name"), Profile.valueOf(rs.getString("profile")),
			rs.getString("status"), (Integer) rs.getObject("created"), (Integer) rs.getObject("updated"),
			(Integer) rs.getObject("unchanged"), (Integer) rs.getObject("skipped"), (Integer) rs.getObject("error_count"),
			rs.getString("errors") == null ? List.of() : JSON.readValue(rs.getString("errors"), List.class),
			rs.getObject("created_at", OffsetDateTime.class), rs.getObject("confirmed_at", OffsetDateTime.class),
			rs.getString("user_email"));

	private record Stored(String fileName, byte[] content) {
	}

	private Stored pending(UUID id) {
		var stored = jdbc.sql("SELECT file_name, content, status FROM member_import WHERE id = ?").param(id)
			.query((rs, n) -> {
				if (!"PREVIEW".equals(rs.getString(3))) {
					throw ApiException.conflict("error.import.done");
				}
				return new Stored(rs.getString(1), rs.getBytes(2));
			})
			.optional();
		return stored.orElseThrow(() -> ApiException.notFound("import"));
	}

	// ---------------------------------------------------------------- analysis

	private record Planned(int line, Action action, String name, MemberData existing, MemberData target,
			List<GroupRef> groups, List<String> changes, Map<String, String> errors, String duplicateOf) {
	}

	private record Analysis(Profile profile, CsvReader.Result csv, List<Planned> rows) {
	}

	private Preview preview(UUID id, String fileName, Analysis a) {
		var results = a.rows().stream()
			.map(r -> new RowResult(r.line(), r.action(), r.name(), r.changes(), r.errors(), r.duplicateOf()))
			.toList();
		int created = count(a, Action.NEW);
		int updated = count(a, Action.CHANGED);
		int unchanged = count(a, Action.UNCHANGED);
		return new Preview(id, fileName, a.profile(), a.csv().charset().name(), String.valueOf(a.csv().separator()),
				a.rows().size(), created + updated + unchanged, created, updated, unchanged,
				results.stream().filter(r -> r.action() == Action.ERROR).toList(),
				results.stream().filter(r -> r.duplicateOf() != null).toList(),
				results.stream().filter(r -> r.action() == Action.NEW || r.action() == Action.CHANGED).toList());
	}

	private static int count(Analysis a, Action action) {
		return (int) a.rows().stream().filter(r -> r.action() == action).count();
	}

	private Analysis analyse(byte[] content) {
		CsvReader.Result csv = CsvReader.read(content);
		Map<String, Integer> index = MemberColumns.index(csv.header());
		if (!index.containsKey(MemberColumns.LAST_NAME) && !index.containsKey(MemberColumns.COMPANY)) {
			throw ApiException.validation("file", "error.import.unknownFormat");
		}
		Profile profile = index.containsKey(MemberColumns.NUMBER) ? Profile.CLUBNESH : Profile.CLUBDESK;
		LocalDate today = LocalDate.now(clock);
		Existing existing = loadExisting(today);
		Map<String, CustomField> fields = new HashMap<>();
		customFields.list().forEach(f -> fields.put(f.name().toLowerCase(Locale.ROOT), f));
		List<RemarkKey> keys = remarkKeys.list();

		var planned = new ArrayList<Planned>();
		var seenIds = new HashMap<String, Integer>();
		var newPersons = new HashMap<String, Integer>();
		for (CsvReader.Row row : csv.rows()) {
			planned.add(analyseRow(row, index, profile, existing, fields, keys, seenIds, newPersons, today));
		}
		return new Analysis(profile, csv, planned);
	}

	private Planned analyseRow(CsvReader.Row row, Map<String, Integer> index, Profile profile, Existing existing,
			Map<String, CustomField> fields, List<RemarkKey> keys, Map<String, Integer> seenIds,
			Map<String, Integer> newPersons, LocalDate today) {
		var errors = new LinkedHashMap<String, String>();
		var values = new LinkedHashMap<String, Object>();
		for (Column c : MemberColumns.MEMBER) {
			Integer i = index.get(c.header());
			if (i == null || c.header().equals(MemberColumns.REMARKS)) {
				continue;
			}
			try {
				values.put(c.dbColumn(), MemberColumns.parse(c.kind(), row.get(i)));
			}
			catch (BadValue e) {
				errors.put(c.header(), texts.get(e.getMessage()));
			}
		}
		String name = MemberService.displayName((String) values.get("first_name"), (String) values.get("last_name"),
				(String) values.get("company"));

		// Remarks: mapped "Schlüssel: Wert" lines become guardians or custom fields, the rest stays.
		List<Guardian> fileGuardians = null;
		var custom = new LinkedHashMap<String, String>();
		if (index.containsKey(MemberColumns.REMARKS) && profile == Profile.CLUBNESH) {
			String remarks = row.get(index.get(MemberColumns.REMARKS)).strip();
			values.put("remarks", remarks.isEmpty() ? null : remarks);
		}
		else if (index.containsKey(MemberColumns.REMARKS)) {
			var remaining = new ArrayList<String>();
			var remarkGuardians = new ArrayList<Guardian>();
			for (String line : row.get(index.get(MemberColumns.REMARKS)).split("\\R")) {
				RemarkKey key = null;
				Matcher m = REMARK_LINE.matcher(line);
				if (m.matches()) {
					key = keys.stream().filter(k -> k.key().equalsIgnoreCase(m.group(1))).findFirst().orElse(null);
				}
				if (key == null || key.target() == Target.REMARK || m.group(2).isEmpty()) {
					if (!line.isBlank()) {
						remaining.add(line.strip());
					}
				}
				else if (key.target() == Target.GUARDIAN) {
					remarkGuardians.add(new Guardian(key.value(), null, m.group(2), null, null, null, null, null));
				}
				else {
					custom.put(key.value(), m.group(2));
				}
			}
			values.put("remarks", remaining.isEmpty() ? null : String.join("\n", remaining));
			if (!remarkGuardians.isEmpty()) {
				fileGuardians = remarkGuardians;
			}
		}

		// ClubNesh columns: guardians and custom fields.
		Set<String> clearedFields = new HashSet<>();
		if (profile == Profile.CLUBNESH) {
			if (index.containsKey(MemberColumns.guardianColumn(1, "Name"))) {
				fileGuardians = new ArrayList<>();
				for (int p = 1; p <= 2; p++) {
					var parts = new HashMap<String, String>();
					for (String part : MemberColumns.GUARDIAN_PARTS) {
						Integer i = index.get(MemberColumns.guardianColumn(p, part));
						String v = i == null ? "" : row.get(i).trim();
						parts.put(part, v.isEmpty() ? null : v);
					}
					if (parts.values().stream().allMatch(Objects::isNull)) {
						continue;
					}
					UUID linked = null;
					String number = parts.get("Mitgliedernummer");
					if (number != null) {
						linked = existing.byNumber().get(number);
						if (linked == null) {
							errors.put(MemberColumns.guardianColumn(p, "Mitgliedernummer"),
									texts.get("error.import.unknownMember"));
						}
					}
					fileGuardians.add(linked != null
							? new Guardian(parts.get("Beziehung"), linked, null, null, null, null, null, null)
							: new Guardian(parts.get("Beziehung"), null, parts.get("Name"), parts.get("E-Mail"),
									parts.get("Telefon"), parts.get("Adresse"), parts.get("PLZ"), parts.get("Ort")));
				}
			}
			index.forEach((header, i) -> {
				if (header.startsWith(MemberColumns.CUSTOM_PREFIX)) {
					String field = header.substring(MemberColumns.CUSTOM_PREFIX.length());
					String v = row.get(i).trim();
					if (v.isEmpty()) {
						clearedFields.add(field);
					}
					else {
						custom.put(field, v);
					}
				}
			});
		}

		// Normalize custom values of existing fields, and use the field's own spelling.
		var normalizedCustom = new LinkedHashMap<String, String>();
		custom.forEach((field, value) -> {
			CustomField f = fields.get(field.toLowerCase(Locale.ROOT));
			if (f == null) {
				normalizedCustom.put(field, value);
				return;
			}
			try {
				normalizedCustom.put(f.name(), CustomFieldService.normalize(f, value));
			}
			catch (ApiException e) {
				errors.put(field, texts.get(e.fieldErrors().values().iterator().next()));
			}
		});

		List<GroupRef> fileGroups = index.containsKey(MemberColumns.GROUPS)
				? MemberColumns.parseGroups(row.get(index.get(MemberColumns.GROUPS))) : null;

		// Find the existing member: ClubNesh by number, otherwise (and as fallback) by external ID.
		MemberData match = null;
		if (profile == Profile.CLUBNESH) {
			String number = row.get(index.get(MemberColumns.NUMBER)).trim();
			if (!number.isEmpty()) {
				match = existing.member(existing.byNumber().get(number));
			}
		}
		String externalId = (String) values.get("external_id");
		if (externalId != null) {
			Integer earlier = seenIds.putIfAbsent(externalId, row.line());
			if (earlier != null) {
				errors.put(MemberColumns.ID, texts.get("error.import.sameId", earlier));
			}
			if (match == null) {
				match = existing.member(existing.byExternalId().get(externalId));
			}
		}

		// Target state: existing data, overwritten by the file's columns.
		var target = new LinkedHashMap<String, Object>();
		if (match != null) {
			var current = MemberService.values(match);
			for (int i = 0; i < MemberService.COLUMNS.size(); i++) {
				target.put(MemberService.COLUMNS.get(i), current.get(i));
			}
		}
		else {
			target.put("status", "ACTIVE");
			target.put("shipping", "EMAIL");
			target.put("never_remind", Boolean.FALSE);
		}
		target.putAll(values);
		LocalDate exit = (LocalDate) target.get("exit_date");
		if (exit != null && !exit.isAfter(today) && !"LEFT".equals(target.get("status"))) {
			target.put("status", "LEFT");
		}
		List<Guardian> guardians = guardians(match, fileGuardians);
		var customTarget = new LinkedHashMap<String, String>(match == null ? Map.of() : match.customFields());
		clearedFields.forEach(f -> customTarget.keySet().removeIf(k -> k.equalsIgnoreCase(f)));
		normalizedCustom.forEach((k, v) -> {
			customTarget.keySet().removeIf(old -> old.equalsIgnoreCase(k));
			customTarget.put(k, v);
		});
		target.put("id", match == null ? null : match.id());
		target.put("number", match == null ? 0L : match.number());
		MemberData data = MemberService.toData(target, guardians, customTarget, List.of(), null);
		try {
			data = MemberService.validate(data);
		}
		catch (ApiException e) {
			e.fieldErrors().forEach((field, text) -> errors.putIfAbsent(column(field), texts.get(text)));
		}

		if (!errors.isEmpty()) {
			return new Planned(row.line(), Action.ERROR, name, match, null, null, List.of(), errors, null);
		}
		if (match == null) {
			String duplicate = duplicate(data, existing, newPersons, row.line());
			return new Planned(row.line(), Action.NEW, name, null, data, fileGroups, List.of(), Map.of(), duplicate);
		}
		var changes = changes(match, data, index, fileGroups, existing, today);
		return new Planned(row.line(), changes.isEmpty() ? Action.UNCHANGED : Action.CHANGED, name, match, data,
				fileGroups, changes, Map.of(), null);
	}

	/**
	 * Guardians of the file; an existing guardian with the same relation and name is kept, so a link to a member
	 * survives. Without guardians in the file the existing ones stay.
	 */
	private static List<Guardian> guardians(MemberData match, List<Guardian> file) {
		List<Guardian> current = match == null ? List.of() : match.guardians();
		if (file == null) {
			return current.stream().map(MemberImportService::stored).toList();
		}
		var result = new ArrayList<Guardian>();
		for (Guardian g : file) {
			var same = current.stream()
				.filter(c -> Objects.equals(lower(c.relation()), lower(g.relation()))
						&& (g.linkedMemberId() != null ? g.linkedMemberId().equals(c.linkedMemberId())
								: c.linkedMemberId() != null && Objects.equals(lower(c.name()), lower(g.name()))))
				.findFirst();
			result.add(same.map(MemberImportService::stored).orElse(g));
		}
		return result;
	}

	/** A guardian as it is saved: linked ones only with relation and link. */
	private static Guardian stored(Guardian g) {
		return g.linkedMemberId() == null ? g
				: new Guardian(g.relation(), g.linkedMemberId(), null, null, null, null, null, null);
	}

	private List<String> changes(MemberData before, MemberData after, Map<String, Integer> index,
			List<GroupRef> fileGroups, Existing existing, LocalDate today) {
		var changes = new ArrayList<String>();
		var a = MemberService.values(before);
		var b = MemberService.values(after);
		for (int i = 0; i < MemberService.COLUMNS.size(); i++) {
			if (!Objects.equals(a.get(i), b.get(i))) {
				String col = MemberService.COLUMNS.get(i);
				changes.add(MemberColumns.MEMBER.stream().filter(c -> c.dbColumn().equals(col)).map(Column::header)
					.findFirst().orElse(col.equals("remarks") ? MemberColumns.REMARKS : col));
			}
		}
		var beforeGuardians = before.guardians().stream().map(MemberImportService::stored).toList();
		if (!beforeGuardians.equals(after.guardians())) {
			changes.add("Erziehungsberechtigte");
		}
		if (!before.customFields().equals(after.customFields())) {
			changes.add("Zusatzfelder");
		}
		if (fileGroups != null && !"LEFT".equals(after.status())) {
			var wanted = fileGroups.stream().map(GroupRef::text).sorted().toList();
			if (!wanted.equals(groups.current(before.id(), today).stream().sorted().toList())) {
				changes.add(MemberColumns.GROUPS);
			}
		}
		return changes;
	}

	private static String duplicate(MemberData data, Existing existing, Map<String, Integer> newPersons, int line) {
		if (MemberService.isBlank(data.lastName()) || MemberService.isBlank(data.firstName())) {
			return null;
		}
		String key = lower(data.lastName()) + "|" + lower(data.firstName()) + "|" + data.birthDate();
		MemberData same = existing.member(existing.byPerson().get(key));
		if (same != null) {
			return same.displayName() + " (Nr. " + same.number() + ")";
		}
		Integer earlier = newPersons.putIfAbsent(key, line);
		return earlier == null ? null : "Zeile " + earlier;
	}

	private static String column(String field) {
		if (field.startsWith("guardians")) {
			return "Erziehungsberechtigte";
		}
		if (field.startsWith("customFields.")) {
			return field.substring("customFields.".length());
		}
		return FIELD_COLUMNS.getOrDefault(field, field);
	}

	private static String lower(String s) {
		return s == null ? null : s.trim().toLowerCase(Locale.ROOT);
	}

	// ---------------------------------------------------------------- existing members

	private record Existing(Map<UUID, MemberData> members, Map<String, UUID> byNumber, Map<String, UUID> byExternalId,
			Map<String, UUID> byPerson) {

		MemberData member(UUID id) {
			return id == null ? null : members.get(id);
		}

	}

	private Existing loadExisting(LocalDate today) {
		var all = new LinkedHashMap<UUID, MemberData>();
		var byNumber = new HashMap<String, UUID>();
		var byExternal = new HashMap<String, UUID>();
		var byPerson = new HashMap<String, UUID>();
		List<UUID> ids = jdbc.sql("SELECT id FROM member WHERE anonymized_at IS NULL ORDER BY number")
			.query(UUID.class)
			.list();
		for (UUID id : ids) {
			MemberData m = members.get(id);
			all.put(id, m);
			byNumber.put(String.valueOf(m.number()), id);
			if (m.externalId() != null) {
				byExternal.put(m.externalId(), id);
			}
			if (!MemberService.isBlank(m.lastName()) && !MemberService.isBlank(m.firstName())) {
				byPerson.putIfAbsent(lower(m.lastName()) + "|" + lower(m.firstName()) + "|" + m.birthDate(), id);
			}
		}
		return new Existing(all, byNumber, byExternal, byPerson);
	}

	// ---------------------------------------------------------------- confirmation helpers

	/** Creates custom fields used by the file but missing in the club: numbers if all values are numbers. */
	private void createMissingFields(List<Planned> rows) {
		var known = new HashSet<String>();
		customFields.list().forEach(f -> known.add(f.name().toLowerCase(Locale.ROOT)));
		var values = new LinkedHashMap<String, List<String>>();
		for (Planned r : rows) {
			if (r.target() != null) {
				r.target().customFields().forEach((k, v) -> {
					if (!known.contains(k.toLowerCase(Locale.ROOT))) {
						values.computeIfAbsent(k, x -> new ArrayList<>()).add(v);
					}
				});
			}
		}
		values.forEach((field, list) -> {
			boolean numbers = list.stream().allMatch(v -> v.trim().matches("-?\\d+([.,]\\d+)?"));
			customFields.create(field, numbers ? "NUMBER" : "TEXT", List.of());
		});
	}

	/** Links guardians given by name to the member of that name, if there is exactly one. */
	private void linkGuardians(List<UUID> memberIds) {
		for (UUID memberId : memberIds) {
			jdbc.sql("""
					UPDATE guardian g SET linked_member_id = m.id, name = NULL, email = NULL, phone = NULL, street = NULL,
					    postal_code = NULL, city = NULL
					FROM member m
					WHERE g.member_id = ? AND g.linked_member_id IS NULL AND m.id <> g.member_id
					  AND m.anonymized_at IS NULL
					  AND lower(trim(coalesce(m.first_name, '') || ' ' || coalesce(m.last_name, ''))) = lower(trim(g.name))
					  AND (SELECT count(*) FROM member o WHERE o.anonymized_at IS NULL
					       AND lower(trim(coalesce(o.first_name, '') || ' ' || coalesce(o.last_name, ''))) = lower(trim(g.name))) = 1""")
				.param(memberId)
				.update();
		}
	}

}
