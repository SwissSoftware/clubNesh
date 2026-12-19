package ch.clubnesh.event;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;
import ch.clubnesh.mail.MailOutbox;
import ch.clubnesh.mail.OutgoingMail;

/**
 * Mails to helpers (design decision 6): one mail per person, priority 1 (bulk), reply to the club's contact address.
 * Queued in the running club transaction, so they only go out if the action is committed.
 */
@Component
class EventMails {

	static final String CONFIRMATION = "EVENT_SIGNUP_CONFIRMATION";
	static final String REMOVED = "EVENT_SIGNUP_REMOVED";
	static final String CANCELLED = "EVENT_CANCELLED";

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", Locale.GERMAN);
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

	record ShiftTime(String task, OffsetDateTime startsAt, OffsetDateTime endsAt) {
	}

	private record Club(String name, String contactEmail) {
	}

	private record EventInfo(String title, String location, OffsetDateTime startsAt, OffsetDateTime endsAt) {
	}

	private final JdbcClient jdbc;
	private final MailOutbox outbox;
	private final Texts texts;
	private final String appUrl;

	EventMails(JdbcClient jdbc, MailOutbox outbox, Texts texts, @Value("${clubnesh.app-url}") String appUrl) {
		this.jdbc = jdbc;
		this.outbox = outbox;
		this.texts = texts;
		this.appUrl = appUrl;
	}

	/** Confirmation with the event, the person's shifts and the personal link. */
	@Transactional(propagation = Propagation.MANDATORY)
	void confirmation(UUID eventId, UUID personId, String email, String firstName, List<ShiftTime> shifts,
			String accessToken) {
		var club = club();
		var event = event(eventId);
		String body = texts.get("mail.event.confirmation.body", greeting(firstName), event.title(), club.name(),
				place(event), shiftList(shifts), personalUrl(accessToken), club.name(), replyHint(club));
		queue(club, CONFIRMATION, personId, email, texts.get("mail.event.confirmation.subject", event.title()), body);
	}

	/** One mail to each helper of a deleted shift. */
	@Transactional(propagation = Propagation.MANDATORY)
	void shiftRemoved(UUID eventId, UUID shiftId) {
		record Helper(UUID id, String email, String firstName, String task, OffsetDateTime startsAt,
				OffsetDateTime endsAt) {
		}
		jdbc.sql("""
				SELECT DISTINCT ON (lower(g.email)) g.id, g.email, g.first_name, s.task, s.starts_at, s.ends_at
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				WHERE g.shift_id = ? AND g.email IS NOT NULL ORDER BY lower(g.email), g.created_at""")
			.param(shiftId)
			.query(Helper.class)
			.list()
			.forEach(h -> removed(eventId, h.id(), h.email(), h.firstName(),
					new ShiftTime(h.task(), h.startsAt(), h.endsAt())));
	}

	/** The helper no longer works in this shift (shift deleted or entry removed by the admin). */
	@Transactional(propagation = Propagation.MANDATORY)
	void removed(UUID eventId, UUID refId, String email, String firstName, ShiftTime shift) {
		var club = club();
		var event = event(eventId);
		String body = texts.get("mail.event.removed.body", greeting(firstName), event.title(), shiftList(List.of(shift)),
				club.name(), replyHint(club));
		queue(club, REMOVED, refId, email, texts.get("mail.event.removed.subject", event.title()), body);
	}

	/** Exactly one cancellation per person (by e-mail), however many shifts they have. */
	@Transactional(propagation = Propagation.MANDATORY)
	void cancelled(UUID eventId) {
		record Helper(UUID personId, String email, String firstName) {
		}
		var club = club();
		var event = event(eventId);
		String subject = texts.get("mail.event.cancelled.subject", event.title());
		jdbc.sql("""
				SELECT DISTINCT ON (lower(g.email)) g.person_id, g.email, g.first_name
				FROM event_signup g JOIN event_shift s ON s.id = g.shift_id
				WHERE s.event_id = ? AND g.email IS NOT NULL ORDER BY lower(g.email), g.created_at""")
			.param(eventId)
			.query(Helper.class)
			.list()
			.forEach(h -> queue(club, CANCELLED, h.personId(), h.email(), subject, texts.get("mail.event.cancelled.body",
					greeting(h.firstName()), event.title(), place(event), club.name(), replyHint(club))));
	}

	String personalUrl(String token) {
		return appUrl + "/e/signup/" + token;
	}

	private void queue(Club club, String kind, UUID refId, String to, String subject, String body) {
		outbox.queue(new OutgoingMail(TenantContext.require(), kind, refId, to, club.contactEmail(), subject, body));
	}

	/** "Reply to this mail" only makes sense if the club has a contact address for the Reply-To. */
	private String replyHint(Club club) {
		return club.contactEmail() == null || club.contactEmail().isBlank() ? "" : texts.get("mail.event.replyHint");
	}

	private String greeting(String firstName) {
		return firstName == null || firstName.isBlank() ? texts.get("mail.event.greeting")
				: texts.get("mail.event.greetingName", firstName.trim());
	}

	private String place(EventInfo event) {
		String when = when(event.startsAt(), event.endsAt());
		return event.location() == null ? when : when + "\n" + event.location();
	}

	private String shiftList(List<ShiftTime> shifts) {
		var sb = new StringBuilder();
		shifts.stream()
			.sorted((a, b) -> a.startsAt().compareTo(b.startsAt()))
			.forEach(s -> sb.append("- ").append(s.task()).append(": ").append(when(s.startsAt(), s.endsAt()))
				.append('\n'));
		return sb.toString().stripTrailing();
	}

	/** "Samstag, 20.06.2027, 18:00–21:00" in Swiss time; the end date is repeated when it is another day. */
	static String when(OffsetDateTime from, OffsetDateTime to) {
		var start = from.atZoneSameInstant(EventService.ZURICH);
		var end = to.atZoneSameInstant(EventService.ZURICH);
		String text = DAY.format(start) + ", " + TIME.format(start) + "–";
		return start.toLocalDate().equals(end.toLocalDate()) ? text + TIME.format(end)
				: text + DAY.format(end) + ", " + TIME.format(end);
	}

	private Club club() {
		return jdbc.sql("SELECT name, contact_email FROM club").query(Club.class).single();
	}

	private EventInfo event(UUID id) {
		return jdbc.sql("SELECT title, location, starts_at, ends_at FROM event WHERE id = ?").param(id)
			.query(EventInfo.class).single();
	}

}
