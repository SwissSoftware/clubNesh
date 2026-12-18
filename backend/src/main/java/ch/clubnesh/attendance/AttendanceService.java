package ch.clubnesh.attendance;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.auth.AuthUser;
import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.group.GroupAccess;
import ch.clubnesh.group.GroupService;
import ch.clubnesh.group.MemberForTrainer;
import ch.clubnesh.member.MemberService;

/**
 * Attendance per training (spec attendance-tracking, design decision 6). Writes are idempotent upserts with the
 * device time {@code recordedAt}: the newest entry wins, and every applied change is written to the history.
 */
@Service
@Transactional
public class AttendanceService {

	public static final String PRESENT = "PRESENT";
	public static final String EXCUSED = "EXCUSED";
	public static final String ABSENT = "ABSENT";
	static final Set<String> STATUSES = Set.of(PRESENT, EXCUSED, ABSENT);

	/** Trainers may correct a training up to this many days after its date; afterwards only the admin. */
	static final int CORRECTION_DAYS = 14;

	/** Device clocks may be ahead by at most this much. */
	static final Duration MAX_CLOCK_SKEW = Duration.ofMinutes(5);

	public record Entry(UUID memberId, long number, String displayName, String firstName, String lastName,
			Integer birthYear, String status, OffsetDateTime recordedAt, String recordedBy, OffsetDateTime updatedAt) {
	}

	public record Guest(UUID id, String name, String phone) {
	}

	public record TrainerRef(UUID userId, String email, String displayName) {
	}

	/**
	 * The attendance list of a training. {@code editable} says whether the current user may still change it,
	 * {@code onlyExcused} whether only "excused" is allowed (training more than a day ahead).
	 */
	public record AttendanceList(UUID trainingId, UUID groupId, String groupName, LocalDate date, LocalTime startTime,
			LocalTime endTime, String location, boolean cancelled, String cancelReason, boolean editable,
			boolean onlyExcused, List<Entry> entries, List<Guest> guests, List<TrainerRef> trainers) {
	}

	public record Change(String status, OffsetDateTime recordedAt) {
	}

	/** Result of a write: {@code applied} is false if a newer entry was already stored. */
	public record Result(Entry entry, boolean applied) {
	}

	public record HistoryEntry(String oldStatus, String newStatus, OffsetDateTime recordedAt, String userEmail,
			OffsetDateTime changedAt) {
	}

	private final JdbcClient jdbc;
	private final GroupAccess access;
	private final GroupService groups;
	private final Clock clock;

	AttendanceService(JdbcClient jdbc, GroupAccess access, GroupService groups, Clock clock) {
		this.jdbc = jdbc;
		this.access = access;
		this.groups = groups;
		this.clock = clock;
	}

	record TrainingRow(UUID id, UUID groupId, String groupName, LocalDate date, LocalTime startTime, LocalTime endTime,
			String location, boolean cancelled, String cancelReason) {
	}

	// ---------------------------------------------------------------- reading

	@Transactional(readOnly = true)
	public AttendanceList list(UUID trainingId) {
		access.requireTrainerOfTraining(trainingId);
		TrainingRow t = training(trainingId);
		var entries = new ArrayList<Entry>();
		var stored = stored(trainingId);
		for (MemberForTrainer m : participants(t)) {
			Stored s = stored.remove(m.memberId());
			entries.add(entry(m.memberId(), m.number(), m.displayName(), m.firstName(), m.lastName(), m.birthYear(), s));
		}
		// Members with a status who are no longer participants (e.g. left the group later) stay visible.
		for (Stored s : stored.values()) {
			entries.add(memberEntry(s.memberId(), s));
		}
		return new AttendanceList(t.id(), t.groupId(), t.groupName(), t.date(), t.startTime(), t.endTime(), t.location(),
				t.cancelled(), t.cancelReason(), !t.cancelled() && mayCorrect(t), onlyExcused(t), entries,
				guests(trainingId), trainers(trainingId));
	}

	/** The history of one entry, newest first (who set which status when). */
	@Transactional(readOnly = true)
	public List<HistoryEntry> history(UUID trainingId, UUID memberId) {
		access.requireTrainerOfTraining(trainingId);
		return jdbc.sql("""
				SELECT old_status, new_status, recorded_at, user_email, changed_at FROM attendance_history
				WHERE training_id = ? AND member_id = ? ORDER BY changed_at DESC, recorded_at DESC""")
			.params(trainingId, memberId)
			.query(HistoryEntry.class)
			.list();
	}

	// ---------------------------------------------------------------- writing

	/** Sets the status of one member; idempotent, last write (by {@code recordedAt}) wins. */
	public Result set(UUID trainingId, UUID memberId, Change change) {
		access.requireTrainerOfTraining(trainingId);
		TrainingRow t = training(trainingId);
		String status = validate(t, change);
		if (!isParticipant(t, memberId) && !hasEntry(trainingId, memberId)) {
			throw ApiException.validation("memberId", "error.attendance.notParticipant");
		}
		boolean applied = upsert(t, memberId, status, change.recordedAt());
		return new Result(memberEntry(memberId, stored(trainingId).get(memberId)), applied);
	}

	/** "Alle anwesend": all participants get {@code status} in one transaction (each entry last write wins). */
	public AttendanceList setAll(UUID trainingId, Change change) {
		access.requireTrainerOfTraining(trainingId);
		TrainingRow t = training(trainingId);
		String status = validate(t, change);
		for (MemberForTrainer m : participants(t)) {
			upsert(t, m.memberId(), status, change.recordedAt());
		}
		return list(trainingId);
	}

	/** Who led the training; replaces the list. Only users who are trainers of the group (or admins) are allowed. */
	public List<TrainerRef> setTrainers(UUID trainingId, List<UUID> userIds) {
		access.requireTrainerOfTraining(trainingId);
		TrainingRow t = training(trainingId);
		requireWritable(t);
		jdbc.sql("DELETE FROM training_trainer WHERE training_id = ?").param(trainingId).update();
		for (UUID user : userIds == null ? List.<UUID>of() : Set.copyOf(userIds)) {
			long allowed = jdbc.sql("""
					SELECT count(*) FROM user_club_role WHERE user_id = ? AND role IN ('TRAINER', 'ADMIN')""")
				.param(user).query(Long.class).single();
			if (allowed == 0) {
				throw ApiException.validation("userIds", "error.attendance.unknownTrainer");
			}
			jdbc.sql("INSERT INTO training_trainer (club_id, training_id, user_id) VALUES (?, ?, ?)")
				.params(TenantContext.require(), trainingId, user)
				.update();
		}
		return trainers(trainingId);
	}

	public Guest addGuest(UUID trainingId, String name, String phone) {
		access.requireTrainerOfTraining(trainingId);
		requireWritable(training(trainingId));
		if (name == null || name.isBlank()) {
			throw ApiException.validation("name", "error.attendance.guestName");
		}
		String cleanPhone = phone == null || phone.isBlank() ? null : phone.trim();
		UUID id = jdbc.sql("""
				INSERT INTO training_guest (club_id, training_id, name, phone, created_by) VALUES (?, ?, ?, ?, ?)
				RETURNING id""")
			.params(TenantContext.require(), trainingId, name.trim(), cleanPhone, CurrentUser.get().userId())
			.query(UUID.class)
			.single();
		return new Guest(id, name.trim(), cleanPhone);
	}

	public void removeGuest(UUID trainingId, UUID guestId) {
		access.requireTrainerOfTraining(trainingId);
		requireWritable(training(trainingId));
		if (jdbc.sql("DELETE FROM training_guest WHERE id = ? AND training_id = ?").params(guestId, trainingId)
			.update() == 0) {
			throw ApiException.notFound("guest");
		}
	}

	// ---------------------------------------------------------------- rules

	private String validate(TrainingRow t, Change change) {
		if (change == null || change.status() == null || !STATUSES.contains(change.status())) {
			throw ApiException.validation("status", "error.attendance.status");
		}
		if (change.recordedAt() == null) {
			throw ApiException.validation("recordedAt", "error.attendance.recordedAt");
		}
		if (change.recordedAt().toInstant().isAfter(Instant.now(clock).plus(MAX_CLOCK_SKEW))) {
			throw ApiException.validation("recordedAt", "error.attendance.recordedAtFuture");
		}
		requireWritable(t);
		if (onlyExcused(t) && !EXCUSED.equals(change.status())) {
			throw ApiException.validation("status", "error.attendance.onlyExcused");
		}
		return change.status();
	}

	private void requireWritable(TrainingRow t) {
		if (t.cancelled()) {
			throw ApiException.conflict("error.attendance.cancelled").with("code", "CANCELLED");
		}
		if (!mayCorrect(t)) {
			throw ApiException.of(HttpStatus.FORBIDDEN, "error.attendance.tooLate", CORRECTION_DAYS)
				.with("code", "CORRECTION_PERIOD_OVER");
		}
	}

	/** The limit depends on the training date only, never on the device time (design decision 6). */
	private boolean mayCorrect(TrainingRow t) {
		return access.isAdmin() || !t.date().plusDays(CORRECTION_DAYS).isBefore(today());
	}

	private boolean onlyExcused(TrainingRow t) {
		return t.date().isAfter(today().plusDays(1));
	}

	/** Upsert with last write wins; history row only when the entry was applied. */
	private boolean upsert(TrainingRow t, UUID memberId, String status, OffsetDateTime recordedAt) {
		AuthUser user = CurrentUser.get();
		String old = jdbc.sql("SELECT status FROM attendance WHERE training_id = ? AND member_id = ?")
			.params(t.id(), memberId).query(String.class).optional().orElse(null);
		int applied = jdbc.sql("""
				INSERT INTO attendance (club_id, training_id, member_id, status, recorded_at, recorded_by, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				ON CONFLICT (training_id, member_id) DO UPDATE
				SET status = excluded.status, recorded_at = excluded.recorded_at, recorded_by = excluded.recorded_by,
				    updated_at = excluded.updated_at
				WHERE attendance.recorded_at < excluded.recorded_at""")
			.params(TenantContext.require(), t.id(), memberId, status, recordedAt, user.userId(), now())
			.update();
		if (applied == 0) {
			return false;
		}
		jdbc.sql("""
				INSERT INTO attendance_history (club_id, training_id, member_id, old_status, new_status, recorded_at,
				                                user_id, user_email, changed_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""")
			.params(TenantContext.require(), t.id(), memberId, old, status, recordedAt, user.userId(), user.email(),
					now())
			.update();
		return true;
	}

	// ---------------------------------------------------------------- helpers

	TrainingRow training(UUID id) {
		return jdbc.sql("""
				SELECT t.id, t.group_id, g.name AS group_name, t.date, t.start_time, t.end_time, t.location,
				       t.cancelled, t.cancel_reason
				FROM training t JOIN training_group g ON g.id = t.group_id WHERE t.id = ?""")
			.param(id)
			.query(TrainingRow.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("training"));
	}

	/** Participants on the training date: members of the group without a leader function. */
	List<MemberForTrainer> participants(TrainingRow t) {
		return groups.membersAt(t.groupId(), t.date()).stream().filter(m -> !m.leader()).toList();
	}

	private boolean isParticipant(TrainingRow t, UUID memberId) {
		return jdbc.sql("""
				SELECT count(*) FROM group_membership gm LEFT JOIN group_function f ON f.id = gm.function_id
				WHERE gm.group_id = ? AND gm.member_id = ? AND gm.valid_from <= ?
				  AND (gm.valid_to IS NULL OR gm.valid_to >= ?) AND NOT coalesce(f.is_leader, false)""")
			.params(t.groupId(), memberId, t.date(), t.date())
			.query(Long.class)
			.single() > 0;
	}

	private boolean hasEntry(UUID trainingId, UUID memberId) {
		return jdbc.sql("SELECT count(*) FROM attendance WHERE training_id = ? AND member_id = ?")
			.params(trainingId, memberId).query(Long.class).single() > 0;
	}

	record Stored(UUID memberId, String status, OffsetDateTime recordedAt, String recordedBy,
			OffsetDateTime updatedAt) {
	}

	private java.util.Map<UUID, Stored> stored(UUID trainingId) {
		var map = new java.util.LinkedHashMap<UUID, Stored>();
		jdbc.sql("""
				SELECT a.member_id, a.status, a.recorded_at, u.email AS recorded_by, a.updated_at
				FROM attendance a LEFT JOIN app_user u ON u.id = a.recorded_by
				WHERE a.training_id = ?""")
			.param(trainingId)
			.query(Stored.class)
			.list()
			.forEach(s -> map.put(s.memberId(), s));
		return map;
	}

	private static Entry entry(UUID memberId, long number, String displayName, String firstName, String lastName,
			Integer birthYear, Stored s) {
		return new Entry(memberId, number, displayName, firstName, lastName, birthYear, s == null ? null : s.status(),
				s == null ? null : s.recordedAt(), s == null ? null : s.recordedBy(),
				s == null ? null : s.updatedAt());
	}

	private Entry memberEntry(UUID memberId, Stored s) {
		record M(long number, String company, String firstName, String lastName, LocalDate birthDate) {
		}
		M m = jdbc.sql("SELECT number, company, first_name, last_name, birth_date FROM member WHERE id = ?")
			.param(memberId)
			.query(M.class)
			.single();
		return entry(memberId, m.number(), MemberService.displayName(m.firstName(), m.lastName(), m.company()),
				m.firstName(), m.lastName(),
				m.birthDate() == null ? null : m.birthDate().getYear(), s);
	}

	private List<Guest> guests(UUID trainingId) {
		return jdbc.sql("SELECT id, name, phone FROM training_guest WHERE training_id = ? ORDER BY created_at, name")
			.param(trainingId)
			.query(Guest.class)
			.list();
	}

	private List<TrainerRef> trainers(UUID trainingId) {
		return jdbc.sql("""
				SELECT u.id AS user_id, u.email, u.display_name FROM training_trainer tt JOIN app_user u ON u.id = tt.user_id
				WHERE tt.training_id = ? ORDER BY lower(coalesce(u.display_name, u.email))""")
			.param(trainingId)
			.query(TrainerRef.class)
			.list();
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
