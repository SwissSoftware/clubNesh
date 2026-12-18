package ch.clubnesh.training;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.auth.CurrentUser;
import ch.clubnesh.auth.Role;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.group.GroupAccess;

/**
 * Training schedule (spec training-groups, design decision 5): series are materialized into trainings up to 12 months
 * ahead, club closures are left out, and changes only touch future trainings without attendance.
 */
@Service
@Transactional
public class TrainingService {

	/** Trainings exist at most this far ahead; the nightly job moves the horizon. */
	static final int MONTHS_AHEAD = 12;

	/** Trainings without attendance; used wherever the plan may change. */
	static final String WITHOUT_ATTENDANCE = "NOT EXISTS (SELECT 1 FROM attendance a WHERE a.training_id = t.id)";

	public record Series(UUID id, UUID groupId, int weekday, LocalTime startTime, LocalTime endTime, String location,
			LocalDate validFrom, LocalDate validTo, LocalDate generatedUntil) {
	}

	public record SeriesInput(Integer weekday, LocalTime startTime, LocalTime endTime, String location,
			LocalDate validFrom, LocalDate validTo) {
	}

	public record Training(UUID id, UUID groupId, String groupName, UUID seriesId, LocalDate date, LocalTime startTime,
			LocalTime endTime, String location, boolean cancelled, String cancelReason, UUID closureId) {
	}

	public record TrainingInput(LocalDate date, LocalTime startTime, LocalTime endTime, String location) {
	}

	public record Closure(UUID id, String label, LocalDate fromDate, LocalDate toDate) {
	}

	private final JdbcClient jdbc;
	private final GroupAccess access;
	private final Clock clock;

	TrainingService(JdbcClient jdbc, GroupAccess access, Clock clock) {
		this.jdbc = jdbc;
		this.access = access;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- series

	@Transactional(readOnly = true)
	public List<Series> series(UUID groupId) {
		access.requireTrainerOf(groupId);
		return jdbc.sql(SERIES + " WHERE group_id = ? ORDER BY valid_from, weekday, start_time").param(groupId)
			.query(Series.class)
			.list();
	}

	public Series createSeries(UUID groupId, SeriesInput in) {
		access.requireTrainerOf(groupId);
		requirePlannable(groupId);
		validate(in);
		UUID id = jdbc.sql("""
				INSERT INTO training_series (club_id, group_id, weekday, start_time, end_time, location, valid_from, valid_to)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), groupId, in.weekday(), in.startTime(), in.endTime(), blank(in.location()),
					in.validFrom(), in.validTo())
			.query(UUID.class)
			.single();
		materialize(id);
		return seriesById(id);
	}

	/**
	 * Changes a series from {@code from} on: trainings before that date and all trainings in the past or with
	 * attendance stay as they are. The old series ends the day before; a new series carries the new values.
	 */
	public Series changeSeries(UUID seriesId, LocalDate from, SeriesInput in) {
		Series old = seriesById(seriesId);
		access.requireTrainerOf(old.groupId());
		requirePlannable(old.groupId());
		validate(in);
		LocalDate today = today();
		LocalDate effective = from == null || from.isBefore(today) ? today : from;
		LocalDate start = in.validFrom() == null || in.validFrom().isBefore(effective) ? effective : in.validFrom();
		if (in.validTo().isBefore(start)) {
			throw ApiException.validation("validTo", "error.training.dates");
		}
		UUID id = jdbc.sql("""
				INSERT INTO training_series (club_id, group_id, weekday, start_time, end_time, location, valid_from, valid_to)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), old.groupId(), in.weekday(), in.startTime(), in.endTime(),
					blank(in.location()), start, in.validTo())
			.query(UUID.class)
			.single();
		// Trainings from the change on that already have attendance stay as they are but belong to the new series,
		// so it does not create a second training on their date.
		jdbc.sql("UPDATE training t SET series_id = ? WHERE series_id = ? AND date >= ? AND NOT " + WITHOUT_ATTENDANCE)
			.params(id, old.id(), effective)
			.update();
		endSeries(old, effective);
		materialize(id);
		return seriesById(id);
	}

	/** Ends a series today: future trainings without attendance are removed. */
	public void deleteSeries(UUID seriesId) {
		Series old = seriesById(seriesId);
		access.requireTrainerOf(old.groupId());
		endSeries(old, today());
	}

	private void endSeries(Series old, LocalDate effective) {
		jdbc.sql("DELETE FROM training t WHERE series_id = ? AND date >= ? AND " + WITHOUT_ATTENDANCE)
			.params(old.id(), effective)
			.update();
		if (!effective.isAfter(old.validFrom())) {
			// Nothing of the old series lies before the change; kept trainings lose the link.
			jdbc.sql("DELETE FROM training_series WHERE id = ?").param(old.id()).update();
		}
		else if (old.validTo().isAfter(effective.minusDays(1))) {
			jdbc.sql("UPDATE training_series SET valid_to = ? WHERE id = ?").params(effective.minusDays(1), old.id())
				.update();
		}
	}

	/** Creates the missing trainings of a series up to its end, at most {@link #MONTHS_AHEAD} ahead. */
	void materialize(UUID seriesId) {
		Series s = seriesById(seriesId);
		boolean archived = jdbc.sql("SELECT archived_at IS NOT NULL FROM training_group WHERE id = ?").param(s.groupId())
			.query(Boolean.class).single();
		if (archived) {
			return;
		}
		LocalDate horizon = today().plusMonths(MONTHS_AHEAD);
		LocalDate until = s.validTo().isBefore(horizon) ? s.validTo() : horizon;
		jdbc.sql("""
				INSERT INTO training (club_id, group_id, series_id, series_date, date, start_time, end_time, location)
				SELECT ?, ?, ?, d::date, d::date, ?, ?, ?
				FROM generate_series(?::date, ?::date, interval '1 day') AS d
				WHERE extract(isodow FROM d) = ?
				  AND NOT EXISTS (SELECT 1 FROM club_closure c WHERE d::date BETWEEN c.from_date AND c.to_date)
				ON CONFLICT (series_id, series_date) DO NOTHING""")
			.params(TenantContext.require(), s.groupId(), s.id(), s.startTime(), s.endTime(), s.location(),
					s.validFrom(), until, s.weekday())
			.update();
		jdbc.sql("UPDATE training_series SET generated_until = ? WHERE id = ?").params(until, s.id()).update();
	}

	/** Nightly: moves the horizon of every running series of the current club. */
	public int extendAll() {
		LocalDate horizon = today().plusMonths(MONTHS_AHEAD);
		var ids = jdbc.sql("""
				SELECT s.id FROM training_series s JOIN training_group g ON g.id = s.group_id
				WHERE g.archived_at IS NULL AND (s.generated_until IS NULL OR s.generated_until < least(s.valid_to, ?))""")
			.param(horizon)
			.query(UUID.class)
			.list();
		ids.forEach(this::materialize);
		return ids.size();
	}

	private Series seriesById(UUID id) {
		return jdbc.sql(SERIES + " WHERE id = ?").param(id).query(Series.class).optional()
			.orElseThrow(() -> ApiException.notFound("series"));
	}

	private static final String SERIES = """
			SELECT id, group_id, weekday, start_time, end_time, location, valid_from, valid_to, generated_until
			FROM training_series""";

	private static void validate(SeriesInput in) {
		var error = ApiException.validation();
		if (in.weekday() == null || in.weekday() < 1 || in.weekday() > 7) {
			error.field("weekday", "error.training.weekday");
		}
		times(error, in.startTime(), in.endTime());
		if (in.validFrom() == null) {
			error.field("validFrom", "error.training.required");
		}
		if (in.validTo() == null) {
			error.field("validTo", "error.training.required");
		}
		else if (in.validFrom() != null && in.validTo().isBefore(in.validFrom())) {
			error.field("validTo", "error.training.dates");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static void times(ApiException error, LocalTime start, LocalTime end) {
		if (start == null) {
			error.field("startTime", "error.training.required");
		}
		if (end == null) {
			error.field("endTime", "error.training.required");
		}
		else if (start != null && !end.isAfter(start)) {
			error.field("endTime", "error.training.time");
		}
	}

	// ---------------------------------------------------------------- trainings

	/** Trainings of a group in a period. Archived groups show no future trainings. */
	@Transactional(readOnly = true)
	public List<Training> trainings(UUID groupId, LocalDate from, LocalDate to) {
		access.requireTrainerOf(groupId);
		return jdbc.sql(TRAINING + "\n" + """
				 WHERE t.group_id = ? AND t.date BETWEEN ? AND ?
				   AND NOT (g.archived_at IS NOT NULL AND t.date >= ?)
				 ORDER BY t.date, t.start_time""")
			.params(groupId, from, to, today())
			.query(Training.class)
			.list();
	}

	/**
	 * The next trainings of the user's groups, today first (trainer start page). An admin without own groups sees all
	 * training groups.
	 */
	@Transactional(readOnly = true)
	public List<Training> upcoming(int days) {
		var user = CurrentUser.get();
		LocalDate today = today();
		boolean own = jdbc.sql("SELECT count(*) FROM group_trainer WHERE user_id = ?").param(user.userId())
			.query(Long.class).single() > 0;
		if (!own && !user.has(Role.ADMIN)) {
			return List.of();
		}
		String filter = own ? " AND EXISTS (SELECT 1 FROM group_trainer gt WHERE gt.group_id = t.group_id AND gt.user_id = ?)"
				: " AND ?::uuid IS NOT NULL";
		return jdbc.sql(TRAINING + "\n" + """
				 WHERE t.date BETWEEN ? AND ? AND g.archived_at IS NULL AND g.type = 'TRAINING'""" + filter + "\n" + """
				 ORDER BY t.date, t.start_time, lower(g.name)""")
			.params(today, today.plusDays(Math.max(0, days)), user.userId())
			.query(Training.class)
			.list();
	}

	@Transactional(readOnly = true)
	public Training training(UUID id) {
		access.requireTrainerOfTraining(id);
		return find(id);
	}

	/** An extra training outside a series. */
	public Training createTraining(UUID groupId, TrainingInput in) {
		access.requireTrainerOf(groupId);
		requirePlannable(groupId);
		validate(in);
		UUID id = jdbc.sql("""
				INSERT INTO training (club_id, group_id, date, start_time, end_time, location) VALUES (?, ?, ?, ?, ?, ?)
				RETURNING id""")
			.params(TenantContext.require(), groupId, in.date(), in.startTime(), in.endTime(), blank(in.location()))
			.query(UUID.class)
			.single();
		return find(id);
	}

	/** Moves a single training (date, time, place); it stays part of its series. */
	public Training updateTraining(UUID id, TrainingInput in) {
		access.requireTrainerOfTraining(id);
		validate(in);
		jdbc.sql("UPDATE training SET date = ?, start_time = ?, end_time = ?, location = ? WHERE id = ?")
			.params(in.date(), in.startTime(), in.endTime(), blank(in.location()), id)
			.update();
		return find(id);
	}

	public Training cancel(UUID id, String reason) {
		access.requireTrainerOfTraining(id);
		if (reason == null || reason.isBlank()) {
			throw ApiException.validation("reason", "error.training.reason");
		}
		jdbc.sql("UPDATE training SET cancelled = true, cancel_reason = ?, closure_id = NULL WHERE id = ?")
			.params(reason.trim(), id)
			.update();
		return find(id);
	}

	public Training uncancel(UUID id) {
		access.requireTrainerOfTraining(id);
		jdbc.sql("UPDATE training SET cancelled = false, cancel_reason = NULL, closure_id = NULL WHERE id = ?").param(id)
			.update();
		return find(id);
	}

	private Training find(UUID id) {
		return jdbc.sql(TRAINING + " WHERE t.id = ?").param(id).query(Training.class).optional()
			.orElseThrow(() -> ApiException.notFound("training"));
	}

	private static final String TRAINING = """
			SELECT t.id, t.group_id, g.name AS group_name, t.series_id, t.date, t.start_time, t.end_time,
			       coalesce(t.location, g.location) AS location, t.cancelled, t.cancel_reason, t.closure_id
			FROM training t JOIN training_group g ON g.id = t.group_id""";

	private static void validate(TrainingInput in) {
		var error = ApiException.validation();
		if (in.date() == null) {
			error.field("date", "error.training.required");
		}
		times(error, in.startTime(), in.endTime());
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	/** Training groups that are not archived can get trainings. */
	private void requirePlannable(UUID groupId) {
		var row = jdbc.sql("SELECT type, archived_at IS NOT NULL AS archived FROM training_group WHERE id = ?")
			.param(groupId)
			.query()
			.singleRow();
		if (!"TRAINING".equals(row.get("type"))) {
			throw ApiException.validation("groupId", "error.group.organization");
		}
		if (Boolean.TRUE.equals(row.get("archived"))) {
			throw ApiException.conflict("error.group.archived");
		}
	}

	// ---------------------------------------------------------------- closures

	@Transactional(readOnly = true)
	public List<Closure> closures() {
		return jdbc.sql("SELECT id, label, from_date, to_date FROM club_closure ORDER BY from_date").query(Closure.class)
			.list();
	}

	/** Planned trainings without attendance in the period are cancelled with the closure's label as reason. */
	public Closure createClosure(String label, LocalDate from, LocalDate to) {
		var error = ApiException.validation();
		if (label == null || label.isBlank()) {
			error.field("label", "error.closure.label");
		}
		if (from == null) {
			error.field("fromDate", "error.training.required");
		}
		if (to == null) {
			error.field("toDate", "error.training.required");
		}
		else if (from != null && to.isBefore(from)) {
			error.field("toDate", "error.training.dates");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		UUID id = jdbc.sql("INSERT INTO club_closure (club_id, label, from_date, to_date) VALUES (?, ?, ?, ?) RETURNING id")
			.params(TenantContext.require(), label.trim(), from, to)
			.query(UUID.class)
			.single();
		jdbc.sql("""
				UPDATE training t SET cancelled = true, cancel_reason = ?, closure_id = ?
				WHERE t.date BETWEEN ? AND ? AND NOT t.cancelled""" + " AND " + WITHOUT_ATTENDANCE)
			.params(label.trim(), id, from, to)
			.update();
		return new Closure(id, label.trim(), from, to);
	}

	/** Trainings cancelled by the closure take place again; series fill the dates they had left out. */
	public void deleteClosure(UUID id) {
		jdbc.sql("UPDATE training SET cancelled = false, cancel_reason = NULL, closure_id = NULL WHERE closure_id = ?")
			.param(id)
			.update();
		if (jdbc.sql("DELETE FROM club_closure WHERE id = ?").param(id).update() == 0) {
			throw ApiException.notFound("closure");
		}
		jdbc.sql("SELECT id FROM training_series").query(UUID.class).list().forEach(this::materialize);
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

}
