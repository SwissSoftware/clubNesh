package ch.clubnesh.event;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/**
 * A club with admin, treasurer and trainer, contact address set. Today is Saturday 2027-05-01, 10:00 Swiss time; the
 * sample event "Sommerfest" is on 2027-06-19 from 14:00 to 24:00.
 */
abstract class EventTestSupport extends IntegrationTest {

	static final String CONTACT = "vorstand@tanzverein.example.ch";

	private static final AtomicInteger IPS = new AtomicInteger();

	@Autowired
	SignupRateLimiter rateLimiter;

	@Autowired
	EventSignups signups;

	UUID club;
	String admin;

	@BeforeEach
	void eventClub() throws Exception {
		clock.set(Instant.parse("2027-05-01T08:00:00Z"));
		rateLimiter.reset();
		club = createClub("tanzverein");
		superuser().sql("UPDATE club SET name = 'Tanzverein Muster', contact_email = ? WHERE id = ?")
			.params(CONTACT, club).update();
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	String createEvent(String title) throws Exception {
		return createEvent(title, null);
	}

	/** An event on 2027-06-19, 14:00–24:00 Swiss time. */
	String createEvent(String title, String deadline) throws Exception {
		String body = json("title", title, "location", "Turnhalle Nord", "description", "Unser Fest",
				"startsAt", "2027-06-19T12:00:00Z", "endsAt", "2027-06-19T22:00:00Z", "signupDeadline", deadline);
		return id(send(admin, post("/api/events"), body).andExpect(status().isCreated()));
	}

	/** A shift; times as UTC instants. */
	String addShift(String event, String task, String from, String to, int needed) throws Exception {
		return id(send(admin, post("/api/events/" + event + "/shifts"),
				json("task", task, "startsAt", from, "endsAt", to, "needed", needed)).andExpect(status().isCreated()));
	}

	void publish(String event) throws Exception {
		setStatus(event, "PUBLISHED").andExpect(status().isOk());
	}

	ResultActions setStatus(String event, String status) throws Exception {
		return send(admin, post("/api/events/" + event + "/status"), json("status", status));
	}

	String detail(String event) throws Exception {
		return mvc.perform(as(get("/api/events/" + event), admin, club)).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
	}

	String publicToken(String event) throws Exception {
		return JsonPath.read(detail(event), "$.publicToken");
	}

	/** A public signup from a fresh IP address, so the rate limit does not interfere. */
	ResultActions signup(String token, String first, String last, String email, String... shifts) throws Exception {
		return signupFrom("10.0.0." + IPS.incrementAndGet() % 250, token, first, last, email, shifts);
	}

	ResultActions signupFrom(String ip, String token, String first, String last, String email, String... shifts)
			throws Exception {
		String body = """
				{"firstName":"%s","lastName":"%s","email":"%s","phone":"079 123 45 67","consent":true,"shiftIds":["%s"]}"""
			.formatted(first, last, email, String.join("\",\"", shifts));
		return mvc.perform(post("/api/public/events/" + token + "/signups").with(r -> {
			r.setRemoteAddr(ip);
			return r;
		}).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** The personal token from the confirmation mail to {@code email}. */
	String personalToken(String email) {
		String body = superuser().sql("""
				SELECT body FROM mail_outbox WHERE recipient = ? AND kind = 'EVENT_SIGNUP_CONFIRMATION'
				ORDER BY created_at DESC LIMIT 1""")
			.param(email).query(String.class).single();
		int start = body.indexOf("/e/signup/") + "/e/signup/".length();
		return body.substring(start, body.indexOf('\n', start)).trim();
	}

	/** Queued mails of the event kinds as "KIND recipient". */
	List<String> eventMails() {
		return superuser().sql("""
				SELECT kind || ' ' || recipient FROM mail_outbox WHERE kind LIKE 'EVENT_%' ORDER BY kind, recipient""")
			.query(String.class).list();
	}

	long signupRows() {
		return superuser().sql("SELECT count(*) FROM event_signup WHERE club_id = ?").param(club).query(Long.class)
			.single();
	}

	static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
