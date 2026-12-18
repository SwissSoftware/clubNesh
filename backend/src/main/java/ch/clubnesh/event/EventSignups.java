package ch.clubnesh.event;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.auth.Tokens;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.event.EventMails.ShiftTime;
import ch.clubnesh.event.PublicLinks.Kind;

/**
 * Signups of helpers: self-signup on the public page, the personal link, entries by the admin and the retention run
 * (spec event-staffing, "Selbsteintrag in Schichten", "Bestätigung und Selbstaustrag", "Einträge von Hand
 * bearbeiten", "Aufbewahrung der Helferdaten").
 */
@Service
@Transactional
public class EventSignups {

	/** Shifts per submission (design decision 5). */
	static final int MAX_SHIFTS = 10;

	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	public record SignupRequest(String firstName, String lastName, String email, String phone, String comment,
			Boolean consent, List<UUID> shiftIds, String website) {
	}

	public record AdminSignup(String firstName, String lastName, String email, String phone, String comment,
			Boolean sendMail) {
	}

	public record PublicShift(UUID id, String task, String description, OffsetDateTime startsAt,
			OffsetDateTime endsAt, int needed, int taken, int free, boolean open) {
	}

	/** What the public page shows: numbers only, no names or contact data of helpers. */
	public record PublicEvent(String clubName, boolean hasLogo, String title, String description, String location,
			OffsetDateTime startsAt, OffsetDateTime endsAt, OffsetDateTime signupDeadline, String status,
			boolean acceptsSignups, int retentionDays, List<PublicShift> shifts) {
	}

	public record SignedUpShift(UUID shiftId, String task, OffsetDateTime startsAt, OffsetDateTime endsAt,
			boolean canWithdraw) {
	}

	public record SignupResult(List<SignedUpShift> shifts) {
	}

	/** What the personal link shows. */
	public record PersonalView(String clubName, boolean hasLogo, String title, String location,
			OffsetDateTime startsAt, OffsetDateTime endsAt, String status, String firstName, String lastName,
			boolean canWithdraw, List<SignedUpShift> shifts) {
	}

	private final JdbcClient jdbc;
	private final EventService events;
	private final PublicLinks links;
	private final EventMails mails;
	private final Audit audit;
	private final Clock clock;
	private final int retentionDays;

	EventSignups(JdbcClient jdbc, EventService events, PublicLinks links, EventMails mails, Audit audit, Clock clock,
			@Value("${clubnesh.events.retention-days:90}") int retentionDays) {
		this.jdbc = jdbc;
		this.events = events;
		this.links = links;
		this.mails = mails;
		this.audit = audit;
		this.clock = clock;
		this.retentionDays = retentionDays;
	}

	// ---------------------------------------------------------------- public page

	/** The event behind a public link; drafts answer like unknown links. */
	@Transactional(readOnly = true)
	public PublicEvent publicEvent(UUID eventId) {
		var e = publicRow(eventId);
		record Row(UUID id, String task, String description, OffsetDateTime startsAt, OffsetDateTime endsAt, int needed,
				int taken) {
		}
		var shifts = jdbc.sql("""
				SELECT s.id, s.task, s.description, s.starts_at, s.ends_at, s.needed,
				       (SELECT count(*) FROM event_signup g WHERE g.shift_id = s.id) AS taken
				FROM event_shift s WHERE s.event_id = ? ORDER BY s.position, s.starts_at, lower(s.task)""")
			.param(eventId)
			.query(Row.class)
			.list()
			.stream()
			.map(s -> new PublicShift(s.id(), s.task(), s.description(), s.startsAt(), s.endsAt(), s.needed(),
					s.taken(), Math.max(0, s.needed() - s.taken()),
					accepts(e.status(), e.signupDeadline(), s.startsAt()) && s.taken() < s.needed()))
			.toList();
		boolean acceptsSignups = shifts.stream().anyMatch(s -> accepts(e.status(), e.signupDeadline(), s.startsAt()));
		return new PublicEvent(clubName(), hasLogo(), e.title(), e.description(), e.location(), e.startsAt(),
				e.endsAt(), e.signupDeadline(), e.status(), acceptsSignups, retentionDays, shifts);
	}

	/**
	 * Signs a person up for one or more shifts, all or nothing (design decision 4): the shifts are locked in id order,
	 * then status, deadline, free places and duplicates are checked.
	 */
	public SignupResult signup(UUID eventId, SignupRequest r) {
		// Shared lock: a status change (e.g. cancelling) waits for running signups and vice versa.
		var e = jdbc.sql("SELECT status, signup_deadline FROM event WHERE id = ? AND status <> 'DRAFT' FOR SHARE")
			.param(eventId)
			.query(EventStatus.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("event"));
		validate(r);
		var requested = new LinkedHashSet<>(r.shiftIds());
		record Locked(UUID id, String task, OffsetDateTime startsAt, OffsetDateTime endsAt, int needed) {
		}
		List<Locked> shifts = jdbc.sql("""
				SELECT id, task, starts_at, ends_at, needed FROM event_shift
				WHERE event_id = ? AND id = ANY (?) ORDER BY id FOR UPDATE""")
			.params(eventId, requested.toArray(UUID[]::new))
			.query(Locked.class)
			.list();
		if (shifts.size() != requested.size()) {
			throw ApiException.validation("shiftIds", "error.event.signup.unknownShift");
		}
		if (shifts.stream().anyMatch(s -> !accepts(e.status(), e.signupDeadline(), s.startsAt()))) {
			throw ApiException.conflict("error.event.signup.closed");
		}
		var full = new ArrayList<UUID>();
		for (Locked s : shifts) {
			if (events.taken(s.id()) >= s.needed()) {
				full.add(s.id());
			}
		}
		var duplicate = jdbc.sql("SELECT shift_id FROM event_signup WHERE shift_id = ANY (?) AND lower(email) = lower(?)")
			.params(requested.toArray(UUID[]::new), r.email().trim())
			.query(UUID.class)
			.list();
		if (!full.isEmpty() || !duplicate.isEmpty()) {
			throw ApiException.conflict(full.isEmpty() ? "error.event.signup.duplicate" : "error.event.signup.full")
				.with("fullShiftIds", full)
				.with("duplicateShiftIds", duplicate);
		}
		String token = PublicLinks.newToken();
		UUID person = newPerson(eventId, token);
		try {
			for (Locked s : shifts) {
				insert(s.id(), person, r.firstName(), r.lastName(), r.email(), r.phone(), r.comment(), "PUBLIC");
			}
		}
		catch (DuplicateKeyException ex) {
			// The same e-mail in a parallel submission; the unique index decides.
			throw ApiException.conflict("error.event.signup.duplicate");
		}
		var times = shifts.stream().map(s -> new ShiftTime(s.task(), s.startsAt(), s.endsAt())).toList();
		mails.confirmation(eventId, person, r.email().trim(), r.firstName(), times, token);
		return new SignupResult(shifts.stream()
			.sorted((a, b) -> a.startsAt().compareTo(b.startsAt()))
			.map(s -> new SignedUpShift(s.id(), s.task(), s.startsAt(), s.endsAt(),
					canWithdraw(e.status(), e.signupDeadline(), s.startsAt())))
			.toList());
	}

	record EventStatus(String status, OffsetDateTime signupDeadline) {
	}

	/** Signups and withdrawals are possible while published, until the deadline or else the start of the shift. */
	private boolean accepts(String status, OffsetDateTime deadline, OffsetDateTime shiftStart) {
		return EventService.PUBLISHED.equals(status) && now().isBefore(deadline != null ? deadline : shiftStart);
	}

	/** Withdrawing also works after the admin closed the event, but only until the same point in time. */
	private boolean canWithdraw(String status, OffsetDateTime deadline, OffsetDateTime shiftStart) {
		return (EventService.PUBLISHED.equals(status) || EventService.CLOSED.equals(status))
				&& now().isBefore(deadline != null ? deadline : shiftStart);
	}

	private void validate(SignupRequest r) {
		var error = ApiException.validation();
		required(error, "firstName", r.firstName(), 100);
		required(error, "lastName", r.lastName(), 100);
		required(error, "phone", r.phone(), 40);
		if (r.email() == null || r.email().isBlank()) {
			error.field("email", "error.event.signup.required");
		}
		else if (r.email().trim().length() > 254 || !EMAIL.matcher(r.email().trim()).matches()) {
			error.field("email", "error.event.signup.email");
		}
		if (r.comment() != null && r.comment().length() > 1000) {
			error.field("comment", "error.event.signup.tooLong", 1000);
		}
		if (!Boolean.TRUE.equals(r.consent())) {
			error.field("consent", "error.event.signup.consent");
		}
		if (r.shiftIds() == null || r.shiftIds().isEmpty() || r.shiftIds().contains(null)) {
			error.field("shiftIds", "error.event.signup.noShift");
		}
		else if (new LinkedHashSet<>(r.shiftIds()).size() > MAX_SHIFTS) {
			error.field("shiftIds", "error.event.signup.tooManyShifts", MAX_SHIFTS);
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
	}

	private static void required(ApiException error, String field, String value, int max) {
		if (value == null || value.isBlank()) {
			error.field(field, "error.event.signup.required");
		}
		else if (value.trim().length() > max) {
			error.field(field, "error.event.signup.tooLong", max);
		}
	}

	// ---------------------------------------------------------------- personal link

	@Transactional(readOnly = true)
	public PersonalView personal(UUID personId) {
		record Person(UUID eventId, String title, String location, OffsetDateTime startsAt, OffsetDateTime endsAt,
				String status, OffsetDateTime signupDeadline) {
		}
		var p = jdbc.sql("""
				SELECT e.id AS event_id, e.title, e.location, e.starts_at, e.ends_at, e.status, e.signup_deadline
				FROM event_signup_person p JOIN event e ON e.id = p.event_id WHERE p.id = ?""")
			.param(personId)
			.query(Person.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("signup"));
		record Row(UUID shiftId, String task, OffsetDateTime startsAt, OffsetDateTime endsAt, String firstName,
				String lastName) {
		}
		var rows = jdbc.sql("""
				SELECT s.id AS shift_id, s.task, s.starts_at, s.ends_at, g.first_name, g.last_name
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				WHERE g.person_id = ? ORDER BY s.starts_at, s.position""")
			.param(personId)
			.query(Row.class)
			.list();
		var shifts = rows.stream()
			.map(r -> new SignedUpShift(r.shiftId(), r.task(), r.startsAt(), r.endsAt(),
					canWithdraw(p.status(), p.signupDeadline(), r.startsAt())))
			.toList();
		return new PersonalView(clubName(), hasLogo(), p.title(), p.location(), p.startsAt(), p.endsAt(), p.status(),
				rows.isEmpty() ? null : rows.get(0).firstName(), rows.isEmpty() ? null : rows.get(0).lastName(),
				shifts.stream().anyMatch(SignedUpShift::canWithdraw), shifts);
	}

	/** Withdraws from one shift, or from all shifts still open when {@code shiftId} is null. */
	public PersonalView withdraw(UUID personId, UUID shiftId) {
		UUID eventId = jdbc.sql("SELECT event_id FROM event_signup_person WHERE id = ?")
			.param(personId)
			.query(UUID.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("signup"));
		var e = jdbc.sql("SELECT status, signup_deadline FROM event WHERE id = ? FOR SHARE")
			.param(eventId)
			.query(EventStatus.class)
			.single();
		record Row(UUID id, UUID shiftId, OffsetDateTime startsAt) {
		}
		var rows = jdbc.sql("""
				SELECT g.id, g.shift_id, s.starts_at FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				WHERE g.person_id = ? AND (?::uuid IS NULL OR g.shift_id = ?)""")
			.params(personId, shiftId, shiftId)
			.query(Row.class)
			.list();
		if (shiftId != null && rows.isEmpty()) {
			throw ApiException.notFound("signup");
		}
		var open = rows.stream().filter(r -> canWithdraw(e.status(), e.signupDeadline(), r.startsAt())).toList();
		if (open.isEmpty() && !rows.isEmpty()) {
			throw ApiException.conflict("error.event.withdraw.closed");
		}
		for (Row r : open) {
			jdbc.sql("DELETE FROM event_signup WHERE id = ?").param(r.id()).update();
		}
		return personal(personId);
	}

	// ---------------------------------------------------------------- admin

	/** An entry by the admin; a confirmation goes only with an e-mail and when chosen. */
	public EventService.EventDetail addByAdmin(UUID eventId, UUID shiftId, AdminSignup r) {
		var event = events.lock(eventId);
		String task = events.lockShift(eventId, shiftId);
		var error = ApiException.validation();
		if (isBlank(r.firstName()) && isBlank(r.lastName())) {
			error.field("lastName", "error.event.signup.name");
		}
		if (isBlank(r.email()) && isBlank(r.phone())) {
			error.field("email", "error.event.signup.emailOrPhone");
		}
		else if (!isBlank(r.email()) && !EMAIL.matcher(r.email().trim()).matches()) {
			error.field("email", "error.event.signup.email");
		}
		if (error.hasFieldErrors()) {
			throw error;
		}
		record Shift(int needed, OffsetDateTime startsAt, OffsetDateTime endsAt) {
		}
		var shift = jdbc.sql("SELECT needed, starts_at, ends_at FROM event_shift WHERE id = ?").param(shiftId)
			.query(Shift.class).single();
		if (events.taken(shiftId) >= shift.needed()) {
			throw ApiException.conflict("error.event.signup.full").with("fullShiftIds", List.of(shiftId));
		}
		String email = isBlank(r.email()) ? null : r.email().trim();
		UUID person = null;
		String token = null;
		if (email != null) {
			token = PublicLinks.newToken();
			person = newPerson(eventId, token);
		}
		try {
			insert(shiftId, person, r.firstName(), r.lastName(), email, r.phone(), r.comment(), "ADMIN");
		}
		catch (DuplicateKeyException ex) {
			throw ApiException.conflict("error.event.signup.duplicate").with("duplicateShiftIds", List.of(shiftId));
		}
		if (email != null && Boolean.TRUE.equals(r.sendMail())) {
			mails.confirmation(eventId, person, email, r.firstName(), List.of(new ShiftTime(task, shift.startsAt(),
					shift.endsAt())), token);
		}
		audit.record(Audit.EVENT_SIGNUP_ADDED, eventId.toString(), Map.of("title", event.title(), "shift", task,
				"name", name(r.firstName(), r.lastName())));
		return events.get(eventId);
	}

	/** Removes an entry; the person is told by mail unless {@code notify} is false. */
	public EventService.EventDetail removeByAdmin(UUID eventId, UUID signupId, boolean notify) {
		var event = events.lock(eventId);
		record Row(UUID shiftId, String task, OffsetDateTime startsAt, OffsetDateTime endsAt, String email,
				String firstName, String lastName) {
		}
		var row = jdbc.sql("""
				SELECT g.shift_id, s.task, s.starts_at, s.ends_at, g.email, g.first_name, g.last_name
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id WHERE g.id = ? AND s.event_id = ?""")
			.params(signupId, eventId)
			.query(Row.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("signup"));
		events.lockShift(eventId, row.shiftId());
		if (notify && row.email() != null) {
			mails.removed(eventId, signupId, row.email(), row.firstName(),
					new ShiftTime(row.task(), row.startsAt(), row.endsAt()));
		}
		jdbc.sql("DELETE FROM event_signup WHERE id = ?").param(signupId).update();
		audit.record(Audit.EVENT_SIGNUP_REMOVED, eventId.toString(), Map.of("title", event.title(), "shift", row.task(),
				"name", name(row.firstName(), row.lastName())));
		return events.get(eventId);
	}

	// ---------------------------------------------------------------- retention

	/**
	 * Removes the personal data of events that ended more than the retention period ago (design decision 8): the
	 * signups stay without names and contacts, so the numbers remain; persons and their links are deleted.
	 */
	public int purgeExpired() {
		OffsetDateTime limit = now().minus(Duration.ofDays(retentionDays));
		var expired = jdbc.sql("SELECT id FROM event WHERE ends_at < ? AND purged_at IS NULL FOR UPDATE")
			.param(limit)
			.query(UUID.class)
			.list();
		if (expired.isEmpty()) {
			return 0;
		}
		UUID[] ids = expired.toArray(UUID[]::new);
		links.delete(jdbc.sql("SELECT id FROM event_signup_person WHERE event_id = ANY (?)").param(ids)
			.query(UUID.class).list());
		jdbc.sql("""
				UPDATE event_signup g SET first_name = NULL, last_name = NULL, email = NULL, phone = NULL, comment = NULL
				FROM event_shift s WHERE s.id = g.shift_id AND s.event_id = ANY (?)""")
			.param(ids)
			.update();
		jdbc.sql("DELETE FROM event_signup_person WHERE event_id = ANY (?)").param(ids).update();
		jdbc.sql("UPDATE event SET purged_at = ? WHERE id = ANY (?)").params(now(), ids).update();
		return expired.size();
	}

	int retentionDays() {
		return retentionDays;
	}

	// ---------------------------------------------------------------- helpers

	private EventService.EventRow publicRow(UUID eventId) {
		var e = events.event(eventId);
		if (EventService.DRAFT.equals(e.status())) {
			throw ApiException.notFound("event");
		}
		return e;
	}

	/** Logo of the club behind a public link. */
	@Transactional(readOnly = true)
	public java.util.Optional<Logo> logo() {
		return jdbc.sql("SELECT logo, logo_content_type FROM club WHERE logo IS NOT NULL")
			.query((rs, n) -> new Logo(rs.getBytes(1), rs.getString(2)))
			.optional();
	}

	public record Logo(byte[] bytes, String contentType) {
	}

	/** Checks that the event behind an EVENT link may be shown (not a draft). */
	@Transactional(readOnly = true)
	public void requirePublic(UUID eventId) {
		publicRow(eventId);
	}

	/** The event of a person, for the logo of the personal page. */
	@Transactional(readOnly = true)
	public void requirePerson(UUID personId) {
		jdbc.sql("SELECT id FROM event_signup_person WHERE id = ?").param(personId).query(UUID.class).optional()
			.orElseThrow(() -> ApiException.notFound("signup"));
	}

	private UUID newPerson(UUID eventId, String token) {
		UUID person = jdbc.sql("""
				INSERT INTO event_signup_person (club_id, event_id, access_token_hash, created_at)
				VALUES (?, ?, ?, ?) RETURNING id""")
			.params(TenantContext.require(), eventId, Tokens.hash(token), now())
			.query(UUID.class)
			.single();
		links.set(Kind.PERSON, token, person);
		return person;
	}

	private void insert(UUID shiftId, UUID person, String firstName, String lastName, String email, String phone,
			String comment, String source) {
		jdbc.sql("""
				INSERT INTO event_signup (club_id, shift_id, person_id, first_name, last_name, email, phone, comment,
				                          source, created_at)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
			.params(TenantContext.require(), shiftId, person, trim(firstName), trim(lastName), trim(email), trim(phone),
					trim(comment), source, now())
			.update();
	}

	private String clubName() {
		return jdbc.sql("SELECT name FROM club").query(String.class).single();
	}

	private boolean hasLogo() {
		return jdbc.sql("SELECT logo IS NOT NULL FROM club").query(Boolean.class).single();
	}

	private static String name(String first, String last) {
		return ((first == null ? "" : first.trim()) + " " + (last == null ? "" : last.trim())).trim();
	}

	private static boolean isBlank(String s) {
		return s == null || s.isBlank();
	}

	private static String trim(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
