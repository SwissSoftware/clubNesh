package ch.clubnesh.event;

import java.io.OutputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;
import ch.clubnesh.event.PublicLinks.Kind;

/**
 * Events and their shifts for the club admin (spec event-staffing, "Anlässe verwalten", "Schichten verwalten",
 * "Status eines Anlasses", "Besetzungsübersicht", "Export der Helferliste").
 */
@Service
@Transactional
public class EventService {

	public static final String DRAFT = "DRAFT";
	public static final String PUBLISHED = "PUBLISHED";
	public static final String CLOSED = "CLOSED";
	public static final String CANCELLED = "CANCELLED";
	static final Set<String> STATUSES = Set.of(DRAFT, PUBLISHED, CLOSED, CANCELLED);

	static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");
	private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

	public record EventInput(String title, String description, String location, OffsetDateTime startsAt,
			OffsetDateTime endsAt, OffsetDateTime signupDeadline) {
	}

	public record EventSummary(UUID id, String title, String location, OffsetDateTime startsAt, OffsetDateTime endsAt,
			OffsetDateTime signupDeadline, String status, int shiftCount, int taken, int needed) {
	}

	/** An entry; {@code memberId}/{@code memberName} are set when the e-mail belongs to a member or guardian. */
	public record Signup(UUID id, String firstName, String lastName, String email, String phone, String comment,
			String source, OffsetDateTime createdAt, UUID memberId, String memberName, String memberMatch) {
	}

	public record Shift(UUID id, String task, String description, OffsetDateTime startsAt, OffsetDateTime endsAt,
			int needed, int position, int taken, List<Signup> signups) {
	}

	public record EventDetail(UUID id, String title, String description, String location, OffsetDateTime startsAt,
			OffsetDateTime endsAt, OffsetDateTime signupDeadline, String status, String publicToken, String publicUrl,
			OffsetDateTime purgedAt, OffsetDateTime createdAt, int taken, int needed, List<Shift> shifts) {
	}

	public record ShiftInput(String task, String description, OffsetDateTime startsAt, OffsetDateTime endsAt,
			Integer needed) {
	}

	private final JdbcClient jdbc;
	private final PublicLinks links;
	private final EventMails mails;
	private final Audit audit;
	private final Texts texts;
	private final Clock clock;
	private final String appUrl;

	EventService(JdbcClient jdbc, PublicLinks links, EventMails mails, Audit audit, Texts texts, Clock clock,
			@Value("${clubnesh.app-url}") String appUrl) {
		this.jdbc = jdbc;
		this.links = links;
		this.mails = mails;
		this.audit = audit;
		this.texts = texts;
		this.clock = clock;
		this.appUrl = appUrl;
	}

	// ---------------------------------------------------------------- events

	@Transactional(readOnly = true)
	public List<EventSummary> list() {
		return jdbc.sql("""
				SELECT e.id, e.title, e.location, e.starts_at, e.ends_at, e.signup_deadline, e.status,
				       (SELECT count(*) FROM event_shift s WHERE s.event_id = e.id) AS shift_count,
				       (SELECT count(*) FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				        WHERE s.event_id = e.id) AS taken,
				       (SELECT coalesce(sum(s.needed), 0) FROM event_shift s WHERE s.event_id = e.id) AS needed
				FROM event e ORDER BY e.starts_at DESC, lower(e.title)""")
			.query(EventSummary.class)
			.list();
	}

	public EventDetail create(EventInput input) {
		validate(input);
		String token = PublicLinks.newToken();
		UUID id = jdbc.sql("""
				INSERT INTO event (club_id, title, description, location, starts_at, ends_at, signup_deadline,
				                   public_token, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), input.title().trim(), blank(input.description()), blank(input.location()),
					input.startsAt(), input.endsAt(), input.signupDeadline(), token, now())
			.query(UUID.class)
			.single();
		links.set(Kind.EVENT, token, id);
		return get(id);
	}

	public EventDetail update(UUID id, EventInput input) {
		lock(id);
		validate(input);
		jdbc.sql("""
				UPDATE event SET title = ?, description = ?, location = ?, starts_at = ?, ends_at = ?, signup_deadline = ?
				WHERE id = ?""")
			.params(input.title().trim(), blank(input.description()), blank(input.location()), input.startsAt(),
					input.endsAt(), input.signupDeadline(), id)
			.update();
		return get(id);
	}

	/** Deletes the event with its shifts, signups and links (scenario "Anlass löschen"). */
	public void delete(UUID id) {
		var event = lock(id);
		var targets = new ArrayList<UUID>(
				jdbc.sql("SELECT id FROM event_signup_person WHERE event_id = ?").param(id).query(UUID.class).list());
		targets.add(id);
		links.delete(targets);
		jdbc.sql("DELETE FROM event WHERE id = ?").param(id).update();
		audit.record(Audit.EVENT_DELETED, id.toString(), Map.of("title", event.title()));
	}

	/**
	 * Status change. Publishing needs a shift; a cancelled event stays cancelled, and cancelling mails every helper once
	 * (scenario "Anlass absagen").
	 */
	public EventDetail setStatus(UUID id, String status) {
		var event = lock(id);
		if (status == null || !STATUSES.contains(status)) {
			throw ApiException.validation("status", "error.event.status");
		}
		if (status.equals(event.status())) {
			return get(id);
		}
		if (CANCELLED.equals(event.status())) {
			throw ApiException.conflict("error.event.cancelledIsFinal");
		}
		if (PUBLISHED.equals(status)
				&& jdbc.sql("SELECT count(*) FROM event_shift WHERE event_id = ?").param(id).query(Long.class).single() == 0) {
			throw ApiException.conflict("error.event.publishNeedsShift");
		}
		jdbc.sql("UPDATE event SET status = ? WHERE id = ?").params(status, id).update();
		if (CANCELLED.equals(status)) {
			mails.cancelled(id);
		}
		String action = switch (status) {
			case PUBLISHED -> Audit.EVENT_PUBLISHED;
			case CLOSED -> Audit.EVENT_CLOSED;
			case CANCELLED -> Audit.EVENT_CANCELLED;
			default -> Audit.EVENT_STATUS_CHANGED;
		};
		audit.record(action, id.toString(), Map.of("title", event.title(), "from", event.status(), "to", status));
		return get(id);
	}

	/** A new public link; the old one stops working at once. */
	public EventDetail renewToken(UUID id) {
		var event = lock(id);
		String token = PublicLinks.newToken();
		jdbc.sql("UPDATE event SET public_token = ? WHERE id = ?").params(token, id).update();
		links.set(Kind.EVENT, token, id);
		audit.record(Audit.EVENT_LINK_RENEWED, id.toString(), Map.of("title", event.title()));
		return get(id);
	}

	@Transactional(readOnly = true)
	public EventDetail get(UUID id) {
		var e = event(id);
		var signupsByShift = new LinkedHashMap<UUID, List<Signup>>();
		record SignupRow(UUID shiftId, UUID id, String firstName, String lastName, String email, String phone,
				String comment, String source, OffsetDateTime createdAt, UUID memberId, String memberName,
				String memberMatch) {
		}
		jdbc.sql("""
				SELECT g.shift_id, g.id, g.first_name, g.last_name, g.email, g.phone, g.comment, g.source, g.created_at,
				       mm.id AS member_id, mm.name AS member_name, mm.kind AS member_match
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				LEFT JOIN LATERAL (
				    SELECT m.id, concat_ws(' ', m.first_name, m.last_name) AS name, x.kind
				    FROM (SELECT m1.id AS member_id, 'MEMBER' AS kind, 0 AS prio FROM member m1
				          WHERE lower(m1.email) = lower(g.email)
				          UNION ALL
				          SELECT gu.member_id, 'GUARDIAN', 1 FROM guardian gu WHERE lower(gu.email) = lower(g.email)) x
				    JOIN member m ON m.id = x.member_id
				    ORDER BY x.prio, lower(m.last_name), lower(m.first_name), m.number
				    LIMIT 1) mm ON g.email IS NOT NULL
				WHERE s.event_id = ?
				ORDER BY g.created_at, lower(g.last_name), lower(g.first_name)""")
			.param(id)
			.query(SignupRow.class)
			.list()
			.forEach(r -> signupsByShift.computeIfAbsent(r.shiftId(), k -> new ArrayList<>())
				.add(new Signup(r.id(), r.firstName(), r.lastName(), r.email(), r.phone(), r.comment(), r.source(),
						r.createdAt(), r.memberId(), r.memberName(), r.memberMatch())));
		record ShiftRow(UUID id, String task, String description, OffsetDateTime startsAt, OffsetDateTime endsAt,
				int needed, int position) {
		}
		var shifts = jdbc.sql("""
				SELECT id, task, description, starts_at, ends_at, needed, position FROM event_shift
				WHERE event_id = ? ORDER BY position, starts_at, lower(task)""")
			.param(id)
			.query(ShiftRow.class)
			.list()
			.stream()
			.map(s -> {
				var signups = signupsByShift.getOrDefault(s.id(), List.of());
				return new Shift(s.id(), s.task(), s.description(), s.startsAt(), s.endsAt(), s.needed(), s.position(),
						signups.size(), signups);
			})
			.toList();
		return new EventDetail(e.id(), e.title(), e.description(), e.location(), e.startsAt(), e.endsAt(),
				e.signupDeadline(), e.status(), e.publicToken(), publicUrl(e.publicToken()), e.purgedAt(), e.createdAt(),
				shifts.stream().mapToInt(Shift::taken).sum(), shifts.stream().mapToInt(Shift::needed).sum(), shifts);
	}

	String publicUrl(String token) {
		return appUrl + "/e/" + token;
	}

	// ---------------------------------------------------------------- shifts

	public Shift createShift(UUID eventId, ShiftInput input) {
		lock(eventId);
		validate(input);
		int position = jdbc.sql("SELECT coalesce(max(position), -1) + 1 FROM event_shift WHERE event_id = ?")
			.param(eventId)
			.query(Integer.class)
			.single();
		UUID id = jdbc.sql("""
				INSERT INTO event_shift (club_id, event_id, task, description, starts_at, ends_at, needed, position)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), eventId, input.task().trim(), blank(input.description()), input.startsAt(),
					input.endsAt(), input.needed(), position)
			.query(UUID.class)
			.single();
		return shift(eventId, id);
	}

	/** Changes a shift; the needed number may not fall below the current signups (scenario "Anzahl unter Besetzung"). */
	public Shift updateShift(UUID eventId, UUID shiftId, ShiftInput input) {
		lock(eventId);
		lockShift(eventId, shiftId);
		validate(input);
		int taken = taken(shiftId);
		if (input.needed() < taken) {
			throw ApiException.validation("needed", "error.event.shift.neededBelowTaken", taken);
		}
		jdbc.sql("UPDATE event_shift SET task = ?, description = ?, starts_at = ?, ends_at = ?, needed = ? WHERE id = ?")
			.params(input.task().trim(), blank(input.description()), input.startsAt(), input.endsAt(), input.needed(),
					shiftId)
			.update();
		return shift(eventId, shiftId);
	}

	/** Deletes a shift; each removed helper gets one mail unless {@code notify} is false. */
	public void deleteShift(UUID eventId, UUID shiftId, boolean notify) {
		var event = lock(eventId);
		var shift = lockShift(eventId, shiftId);
		int taken = taken(shiftId);
		if (notify) {
			mails.shiftRemoved(eventId, shiftId);
		}
		jdbc.sql("DELETE FROM event_shift WHERE id = ?").param(shiftId).update();
		if (taken > 0) {
			audit.record(Audit.EVENT_SHIFT_DELETED, eventId.toString(),
					Map.of("title", event.title(), "shift", shift, "signups", taken));
		}
	}

	/** New order of the shifts; ids not of this event are rejected. */
	public EventDetail reorderShifts(UUID eventId, List<UUID> shiftIds) {
		lock(eventId);
		var existing = jdbc.sql("SELECT id FROM event_shift WHERE event_id = ?").param(eventId).query(UUID.class).set();
		if (shiftIds == null || shiftIds.size() != existing.size() || !existing.containsAll(shiftIds)) {
			throw ApiException.validation("shiftIds", "error.event.shift.order");
		}
		for (int i = 0; i < shiftIds.size(); i++) {
			jdbc.sql("UPDATE event_shift SET position = ? WHERE id = ?").params(i, shiftIds.get(i)).update();
		}
		return get(eventId);
	}

	// ---------------------------------------------------------------- export

	/** Helper list as CSV, sorted by shift start and name (spec "Export der Helferliste"). */
	@Transactional(readOnly = true)
	public void writeCsv(UUID eventId, OutputStream out) {
		event(eventId);
		var csv = CsvWriter.open(out);
		csv.row(texts.get("event.csv.shift"), texts.get("event.csv.start"), texts.get("event.csv.end"),
				texts.get("event.csv.firstName"), texts.get("event.csv.lastName"), texts.get("event.csv.email"),
				texts.get("event.csv.phone"), texts.get("event.csv.comment"), texts.get("event.csv.member"),
				texts.get("event.csv.createdAt"));
		String yes = texts.get("event.csv.yes");
		String no = texts.get("event.csv.no");
		for (var shift : get(eventId).shifts().stream()
			.sorted((a, b) -> a.startsAt().compareTo(b.startsAt()) != 0 ? a.startsAt().compareTo(b.startsAt())
					: Integer.compare(a.position(), b.position()))
			.toList()) {
			shift.signups()
				.stream()
				.sorted((a, b) -> nameKey(a).compareTo(nameKey(b)))
				.forEach(s -> csv.row(java.util.Arrays.asList(shift.task(), time(shift.startsAt()),
						time(shift.endsAt()), s.firstName(), s.lastName(), s.email(), s.phone(), s.comment(),
						s.memberId() != null ? yes : no, time(s.createdAt()))));
		}
		csv.flush();
	}

	private static String nameKey(Signup s) {
		return (s.lastName() == null ? "" : s.lastName().toLowerCase()) + "\u0000"
				+ (s.firstName() == null ? "" : s.firstName().toLowerCase());
	}

	static String time(OffsetDateTime t) {
		return t == null ? "" : CSV_TIME.format(t.atZoneSameInstant(ZURICH));
	}

	@Transactional(readOnly = true)
	public String fileName(UUID eventId) {
		String title = event(eventId).title().replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("(^-|-$)", "");
		return "Helfer-" + (title.isEmpty() ? "Anlass" : title) + ".csv";
	}

	// ---------------------------------------------------------------- helpers

	record EventRow(UUID id, String title, String description, String location, OffsetDateTime startsAt,
			OffsetDateTime endsAt, OffsetDateTime signupDeadline, String status, String publicToken,
			OffsetDateTime purgedAt, OffsetDateTime createdAt) {
	}

	private static final String EVENT_COLUMNS = """
			SELECT id, title, description, location, starts_at, ends_at, signup_deadline, status, public_token, purged_at,
			       created_at FROM event WHERE id = ?""";

	EventRow event(UUID id) {
		return jdbc.sql(EVENT_COLUMNS).param(id).query(EventRow.class).optional()
			.orElseThrow(() -> ApiException.notFound("event"));
	}

	/** The event, locked against concurrent changes and signups; 404 if it is not of this club. */
	EventRow lock(UUID id) {
		return jdbc.sql(EVENT_COLUMNS + " FOR UPDATE").param(id).query(EventRow.class).optional()
			.orElseThrow(() -> ApiException.notFound("event"));
	}

	/** Locks the shift and returns its task; 404 if it is not of the event. */
	String lockShift(UUID eventId, UUID shiftId) {
		return jdbc.sql("SELECT task FROM event_shift WHERE id = ? AND event_id = ? FOR UPDATE")
			.params(shiftId, eventId)
			.query(String.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("shift"));
	}

	int taken(UUID shiftId) {
		return jdbc.sql("SELECT count(*) FROM event_signup WHERE shift_id = ?").param(shiftId).query(Integer.class)
			.single();
	}

	private Shift shift(UUID eventId, UUID shiftId) {
		return get(eventId).shifts().stream().filter(s -> s.id().equals(shiftId)).findFirst().orElseThrow();
	}

	private static void validate(EventInput input) {
		var error = ApiException.validation();
		if (input.title() == null || input.title().isBlank()) {
			error.field("title", "error.event.title");
		}
		if (input.startsAt() == null) {
			error.field("startsAt", "error.event.startsAt");
		}
		if (input.endsAt() == null) {
			error.field("endsAt", "error.event.endsAt");
		}
		else if (input.startsAt() != null && !input.endsAt().isAfter(input.startsAt())) {
			error.field("endsAt", "error.event.endsBeforeStart");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static void validate(ShiftInput input) {
		var error = ApiException.validation();
		if (input.task() == null || input.task().isBlank()) {
			error.field("task", "error.event.shift.task");
		}
		if (input.startsAt() == null) {
			error.field("startsAt", "error.event.startsAt");
		}
		if (input.endsAt() == null) {
			error.field("endsAt", "error.event.endsAt");
		}
		else if (input.startsAt() != null && !input.endsAt().isAfter(input.startsAt())) {
			error.field("endsAt", "error.event.endsBeforeStart");
		}
		if (input.needed() == null || input.needed() < 1) {
			error.field("needed", "error.event.shift.needed");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
