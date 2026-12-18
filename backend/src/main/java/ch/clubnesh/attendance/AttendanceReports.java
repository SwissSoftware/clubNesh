package ch.clubnesh.attendance;

import java.io.OutputStream;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.group.GroupAccess;
import ch.clubnesh.member.MemberService;

/**
 * Attendance reports (spec attendance-tracking): per group with rate, per member over all groups, and the CSV export
 * with one row per member and one column per training. Cancelled trainings never count.
 */
@Service
@Transactional(readOnly = true)
public class AttendanceReports {

	/** Abbreviations in the CSV export. */
	static final Map<String, String> CODES = Map.of(AttendanceService.PRESENT, "A", AttendanceService.EXCUSED, "E",
			AttendanceService.ABSENT, "U");

	public record MemberRate(UUID memberId, long number, String displayName, Integer birthYear, int trainings,
			int present, int excused, int absent, int notRecorded, Integer rate) {
	}

	public record GroupReport(UUID groupId, LocalDate from, LocalDate to, int trainings, List<MemberRate> members) {
	}

	public record MemberTraining(UUID trainingId, UUID groupId, String groupName, LocalDate date, LocalTime startTime,
			String status) {
	}

	public record MemberReport(UUID memberId, String displayName, LocalDate from, LocalDate to,
			List<MemberTraining> trainings) {
	}

	private final JdbcClient jdbc;
	private final GroupAccess access;
	private final Clock clock;

	AttendanceReports(JdbcClient jdbc, GroupAccess access, Clock clock) {
		this.jdbc = jdbc;
		this.access = access;
		this.clock = clock;
	}

	record TrainingRef(UUID id, LocalDate date, LocalTime startTime) {
	}

	record Participation(UUID trainingId, UUID memberId, String status) {
	}

	record MemberRow(UUID id, long number, String firstName, String lastName, String company, LocalDate birthDate) {
	}

	/** Per member of the group: trainings held in the period (up to today), counts per status and the rate. */
	public GroupReport group(UUID groupId, LocalDate from, LocalDate to) {
		access.requireTrainerOf(groupId);
		requirePeriod(from, to);
		LocalDate today = LocalDate.now(clock);
		List<TrainingRef> trainings = trainings(groupId, from, to.isAfter(today) ? today : to);
		var perMember = new LinkedHashMap<UUID, int[]>();
		for (Participation p : participations(groupId, trainings)) {
			int[] c = perMember.computeIfAbsent(p.memberId(), k -> new int[4]);
			switch (p.status() == null ? "" : p.status()) {
				case AttendanceService.PRESENT -> c[0]++;
				case AttendanceService.EXCUSED -> c[1]++;
				case AttendanceService.ABSENT -> c[2]++;
				default -> c[3]++;
			}
		}
		var rows = new ArrayList<MemberRate>();
		for (MemberRow m : members(perMember.keySet())) {
			int[] c = perMember.get(m.id());
			int total = c[0] + c[1] + c[2] + c[3];
			rows.add(new MemberRate(m.id(), m.number(), display(m),
					m.birthDate() == null ? null : m.birthDate().getYear(), total, c[0], c[1], c[2], c[3],
					total == 0 ? null : (int) Math.round(c[0] * 100.0 / total)));
		}
		return new GroupReport(groupId, from, to, trainings.size(), rows);
	}

	/** All trainings of a member's groups in the period with date and status (admin). */
	public MemberReport member(UUID memberId, LocalDate from, LocalDate to) {
		requirePeriod(from, to);
		MemberRow m = members(java.util.Set.of(memberId)).stream().findFirst()
			.orElseThrow(() -> ApiException.notFound("member"));
		var list = jdbc.sql("""
				SELECT t.id AS training_id, t.group_id, g.name AS group_name, t.date, t.start_time, a.status
				FROM training t JOIN training_group g ON g.id = t.group_id
				LEFT JOIN attendance a ON a.training_id = t.id AND a.member_id = ?
				WHERE NOT t.cancelled AND t.date BETWEEN ? AND ?
				  AND (a.member_id IS NOT NULL OR EXISTS (
				      SELECT 1 FROM group_membership gm LEFT JOIN group_function f ON f.id = gm.function_id
				      WHERE gm.group_id = t.group_id AND gm.member_id = ? AND gm.valid_from <= t.date
				        AND (gm.valid_to IS NULL OR gm.valid_to >= t.date) AND NOT coalesce(f.is_leader, false)))
				ORDER BY t.date, t.start_time, lower(g.name)""")
			.params(memberId, from, to, memberId)
			.query(MemberTraining.class)
			.list();
		return new MemberReport(memberId, display(m), from, to, list);
	}

	/** CSV for a group and period: one row per member, one column per (not cancelled) training, status abbreviated. */
	public void exportCsv(UUID groupId, LocalDate from, LocalDate to, OutputStream out) {
		access.requireTrainerOf(groupId);
		requirePeriod(from, to);
		List<TrainingRef> trainings = trainings(groupId, from, to);
		var status = new HashMap<UUID, Map<UUID, String>>();
		var memberIds = new java.util.LinkedHashSet<UUID>();
		for (Participation p : participations(groupId, trainings)) {
			memberIds.add(p.memberId());
			if (p.status() != null) {
				status.computeIfAbsent(p.memberId(), k -> new HashMap<>()).put(p.trainingId(), CODES.get(p.status()));
			}
		}
		var dateCounts = new HashMap<LocalDate, Integer>();
		trainings.forEach(t -> dateCounts.merge(t.date(), 1, Integer::sum));
		var header = new ArrayList<Object>(List.of("Nr", "Name", "Jahrgang"));
		var dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy");
		for (TrainingRef t : trainings) {
			// Two trainings on the same day are told apart by their start time.
			header.add(t.date().format(dateFormat) + (dateCounts.get(t.date()) > 1 ? " " + t.startTime() : ""));
		}
		header.addAll(List.of("Anwesend", "Entschuldigt", "Abwesend", "Quote %"));
		var csv = CsvWriter.open(out);
		csv.row(header);
		for (MemberRow m : members(memberIds)) {
			var row = new ArrayList<Object>(List.of(m.number(), display(m),
					m.birthDate() == null ? "" : m.birthDate().getYear()));
			Map<UUID, String> own = status.getOrDefault(m.id(), Map.of());
			int present = 0;
			int excused = 0;
			int absent = 0;
			int held = 0;
			LocalDate today = LocalDate.now(clock);
			for (TrainingRef t : trainings) {
				String code = own.getOrDefault(t.id(), "");
				row.add(code);
				present += code.equals("A") ? 1 : 0;
				excused += code.equals("E") ? 1 : 0;
				absent += code.equals("U") ? 1 : 0;
				held += !t.date().isAfter(today) ? 1 : 0;
			}
			row.addAll(List.of(present, excused, absent, held == 0 ? "" : Math.round(present * 100.0 / held)));
			csv.row(row);
		}
		csv.flush();
	}

	// ---------------------------------------------------------------- helpers

	private List<TrainingRef> trainings(UUID groupId, LocalDate from, LocalDate to) {
		return jdbc.sql("""
				SELECT id, date, start_time FROM training WHERE group_id = ? AND NOT cancelled AND date BETWEEN ? AND ?
				ORDER BY date, start_time""")
			.params(groupId, from, to)
			.query(TrainingRef.class)
			.list();
	}

	/**
	 * Who took part in which training: participants on the training date (no leaders) and everyone with a stored
	 * status, so entries of members who left later still count.
	 */
	private List<Participation> participations(UUID groupId, List<TrainingRef> trainings) {
		if (trainings.isEmpty()) {
			return List.of();
		}
		UUID[] ids = trainings.stream().map(TrainingRef::id).toArray(UUID[]::new);
		return jdbc.sql("""
				WITH p AS (
				    SELECT t.id AS training_id, gm.member_id
				    FROM training t
				    JOIN group_membership gm ON gm.group_id = ? AND gm.valid_from <= t.date
				                            AND (gm.valid_to IS NULL OR gm.valid_to >= t.date)
				    LEFT JOIN group_function f ON f.id = gm.function_id
				    WHERE t.id = ANY(?) AND NOT coalesce(f.is_leader, false)
				    UNION
				    SELECT training_id, member_id FROM attendance WHERE training_id = ANY(?))
				SELECT p.training_id, p.member_id, a.status
				FROM p LEFT JOIN attendance a ON a.training_id = p.training_id AND a.member_id = p.member_id""")
			.params(groupId, ids, ids)
			.query(Participation.class)
			.list();
	}

	private List<MemberRow> members(java.util.Set<UUID> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("""
				SELECT id, number, first_name, last_name, company, birth_date FROM member WHERE id = ANY(?)
				ORDER BY lower(coalesce(nullif(last_name, ''), company)), lower(first_name), number""")
			.param(new HashSet<>(ids).toArray(UUID[]::new))
			.query(MemberRow.class)
			.list();
	}

	private static String display(MemberRow m) {
		return MemberService.displayName(m.firstName(), m.lastName(), m.company());
	}

	private static void requirePeriod(LocalDate from, LocalDate to) {
		if (from == null || to == null || to.isBefore(from)) {
			throw ApiException.validation("to", "error.training.dates");
		}
		if (from.plusYears(5).isBefore(to)) {
			throw ApiException.validation("to", "error.attendance.periodTooLong");
		}
	}

}
