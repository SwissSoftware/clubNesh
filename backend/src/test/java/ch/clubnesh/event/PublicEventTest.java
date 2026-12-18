package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.support.TestImages;

/**
 * Tasks 3.1 to 3.4: public page, self-signup, protection of the form and the personal link (spec "Öffentlicher
 * Link", "Selbsteintrag in Schichten", "Bestätigung und Selbstaustrag").
 */
class PublicEventTest extends EventTestSupport {

	String event;
	String token;
	String bar;
	String abbau;

	@Autowired
	PostgreSQLContainer postgres;

	@BeforeEach
	void publishedEvent() throws Exception {
		event = createEvent("Sommerfest");
		bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);
		abbau = addShift(event, "Abbau", "2027-06-19T21:00:00Z", "2027-06-19T22:00:00Z", 3);
		publish(event);
		token = publicToken(event);
	}

	// ---------------------------------------------------------------- 3.1 public link

	@Test
	void publicPageShowsOnlyNumbers() throws Exception {
		signup(token, "Geheim", "Helferin", "geheim@example.ch", bar).andExpect(status().isCreated());

		String body = mvc.perform(get("/api/public/events/" + token)).andExpect(status().isOk())
			.andExpect(jsonPath("$.clubName").value("Tanzverein Muster"))
			.andExpect(jsonPath("$.title").value("Sommerfest"))
			.andExpect(jsonPath("$.location").value("Turnhalle Nord"))
			.andExpect(jsonPath("$.retentionDays").value(90))
			.andExpect(jsonPath("$.shifts[0].task").value("Bar"))
			.andExpect(jsonPath("$.shifts[0].taken").value(1))
			.andExpect(jsonPath("$.shifts[0].free").value(1))
			.andExpect(jsonPath("$.shifts[0].open").value(true))
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("Geheim", "Helferin", "geheim@example.ch", "079", "signups", "email",
				CONTACT);
	}

	@Test
	void draftAndUnknownLinkGiveTheSameAnswer() throws Exception {
		String draft = publicToken(createEvent("Entwurf"));

		String a = mvc.perform(get("/api/public/events/" + draft)).andExpect(status().isNotFound()).andReturn()
			.getResponse().getContentAsString();
		String b = mvc.perform(get("/api/public/events/AAAAAAAAAAAAAAAAAAAAAA")).andExpect(status().isNotFound())
			.andReturn().getResponse().getContentAsString();
		assertThat(a.replace("/api/public/events/" + draft, "")).isEqualTo(b.replace(
				"/api/public/events/AAAAAAAAAAAAAAAAAAAAAA", ""));
		signup(draft, "A", "B", "a@example.ch", bar).andExpect(status().isNotFound());
		mvc.perform(get("/api/public/events/" + draft + "/logo")).andExpect(status().isNotFound());
	}

	@Test
	void logoOfTheClubWithoutLogin() throws Exception {
		mvc.perform(get("/api/public/events/" + token + "/logo")).andExpect(status().isNotFound());
		mvc.perform(as(multipart(HttpMethod.PUT, "/api/club/logo")
			.file(new MockMultipartFile("file", "logo.png", "image/png", TestImages.png())), admin, club))
			.andExpect(status().isNoContent());

		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.hasLogo").value(true));
		mvc.perform(get("/api/public/events/" + token + "/logo")).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- 3.2 signup

	@Test
	void signupForTwoShiftsWithConfirmation() throws Exception {
		signup(token, "Lea", "Helfer", "lea@example.ch", bar, abbau).andExpect(status().isCreated())
			.andExpect(jsonPath("$.shifts[0].task").value("Bar"))
			.andExpect(jsonPath("$.shifts[1].task").value("Abbau"));

		assertThat(signupRows()).isEqualTo(2);
		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_CONFIRMATION lea@example.ch");
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].free").value(1))
			.andExpect(jsonPath("$.shifts[1].free").value(2));
	}

	@Test
	void missingFieldsAndConsentStoreNothing() throws Exception {
		mvc.perform(post("/api/public/events/" + token + "/signups").contentType(MediaType.APPLICATION_JSON)
			.content("{\"firstName\":\"Lea\",\"lastName\":\"Helfer\",\"email\":\"kein-mail\",\"shiftIds\":[\"" + bar
					+ "\"]}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").value("Bitte eine gültige E-Mail-Adresse angeben."))
			.andExpect(jsonPath("$.errors.phone").exists())
			.andExpect(jsonPath("$.errors.consent").value("Bitte dem Datenschutzhinweis zustimmen."));
		mvc.perform(post("/api/public/events/" + token + "/signups").contentType(MediaType.APPLICATION_JSON)
			.content("{\"firstName\":\"Lea\",\"lastName\":\"Helfer\",\"phone\":\"1\",\"consent\":true,\"shiftIds\":[]}"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.email").exists())
			.andExpect(jsonPath("$.errors.shiftIds").exists());
		assertThat(signupRows()).isZero();
		assertThat(eventMails()).isEmpty();
	}

	@Test
	void atMostTenShiftsPerSubmission() throws Exception {
		var shifts = new ArrayList<String>();
		for (int i = 0; i < 11; i++) {
			shifts.add(addShift(event, "Schicht " + i, "2027-06-19T12:00:00Z", "2027-06-19T13:00:00Z", 1));
		}
		signup(token, "Lea", "Helfer", "lea@example.ch", shifts.toArray(String[]::new))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.shiftIds").value("Höchstens 10 Schichten auf einmal."));
		signup(token, "Lea", "Helfer", "lea@example.ch", shifts.subList(0, 10).toArray(String[]::new))
			.andExpect(status().isCreated());
	}

	@Test
	void fullShiftRejectsTheWholeSubmission() throws Exception {
		signup(token, "Ana", "Eins", "ana@example.ch", bar).andExpect(status().isCreated());
		signup(token, "Ben", "Zwei", "ben@example.ch", bar).andExpect(status().isCreated());

		signup(token, "Cem", "Drei", "cem@example.ch", abbau, bar).andExpect(status().isConflict())
			.andExpect(jsonPath("$.fullShiftIds[0]").value(bar))
			.andExpect(jsonPath("$.detail").value("Eine gewählte Schicht ist inzwischen voll. Es wurde nichts gespeichert."));

		assertThat(signupRows()).isEqualTo(2);
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].open").value(false))
			.andExpect(jsonPath("$.shifts[1].taken").value(0));
	}

	@Test
	void sameEmailTwiceInAShiftIsRejected() throws Exception {
		signup(token, "Lea", "Helfer", "lea@example.ch", abbau).andExpect(status().isCreated());

		signup(token, "Lea", "Helfer", "LEA@example.ch", abbau, bar).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicateShiftIds[0]").value(abbau))
			.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("bereits ein Eintrag")));
		assertThat(signupRows()).isEqualTo(1);
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isCreated());
	}

	@Test
	void closedCancelledAndAfterDeadlineAcceptNothing() throws Exception {
		setStatus(event, "CLOSED");
		mvc.perform(get("/api/public/events/" + token)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CLOSED"))
			.andExpect(jsonPath("$.acceptsSignups").value(false));
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isConflict());

		String withDeadline = createEvent("Mit Frist", "2027-06-01T22:00:00Z");
		String kasse = addShift(withDeadline, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);
		publish(withDeadline);
		String other = publicToken(withDeadline);
		clock.set(Instant.parse("2027-06-01T22:00:00Z"));
		mvc.perform(get("/api/public/events/" + other)).andExpect(jsonPath("$.acceptsSignups").value(false));
		signup(other, "Lea", "Helfer", "lea@example.ch", kasse).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Für diesen Anlass sind keine Einträge mehr möglich."));
		assertThat(signupRows()).isZero();
	}

	@Test
	void withoutDeadlineTheShiftStartIsTheLimit() throws Exception {
		clock.set(Instant.parse("2027-06-19T16:00:00Z"));

		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].open").value(false))
			.andExpect(jsonPath("$.shifts[1].open").value(true));
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isConflict());
		signup(token, "Lea", "Helfer", "lea@example.ch", abbau).andExpect(status().isCreated());
	}

	/**
	 * Several people for the last place at the same moment. A table lock held by the test lets every request read the
	 * occupancy before any may insert, so without the row locks of the service all of them would be saved.
	 */
	@Test
	void peopleForTheLastPlaceInParallel() throws Exception {
		signup(token, "Ana", "Eins", "ana@example.ch", bar).andExpect(status().isCreated());
		String abbau = addShift(event, "Abbau gross", "2027-06-19T21:00:00Z", "2027-06-19T22:00:00Z", 20);
		int people = 4;
		var executor = Executors.newFixedThreadPool(people);
		try (Connection gate = DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(),
				postgres.getPassword())) {
			gate.setAutoCommit(false);
			gate.createStatement().execute("LOCK TABLE event_signup IN SHARE ROW EXCLUSIVE MODE");
			var tasks = new ArrayList<Future<Integer>>();
			for (int i = 0; i < people; i++) {
				String n = String.valueOf(i);
				// Each person also takes a place in "Abbau gross", which must not be saved for those who lose.
				Callable<Integer> call = () -> signup(token, "P" + n, "Parallel", "p" + n + "@example.ch", abbau, bar)
					.andReturn().getResponse().getStatus();
				tasks.add(executor.submit(call));
			}
			awaitWaiting(people);
			gate.commit();
			var statuses = new ArrayList<Integer>();
			for (var t : tasks) {
				statuses.add(t.get(30, TimeUnit.SECONDS));
			}
			assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
			assertThat(statuses).filteredOn(s -> s == 409).hasSize(people - 1);
		}
		finally {
			executor.shutdownNow();
		}
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].taken").value(2))
			.andExpect(jsonPath("$.shifts[2].taken").value(1));
	}

	/** Waits until {@code count} sessions of the application wait for a lock. */
	private void awaitWaiting(int count) throws InterruptedException {
		for (int i = 0; i < 300; i++) {
			long waiting = superuser().sql("""
					SELECT count(*) FROM pg_stat_activity WHERE usename = 'clubnesh_app' AND wait_event_type = 'Lock'""")
				.query(Long.class).single();
			if (waiting >= count) {
				return;
			}
			Thread.sleep(20);
		}
		throw new AssertionError("Requests did not reach the lock");
	}

	// ---------------------------------------------------------------- 3.3 protection

	@Test
	void honeypotIsAcceptedButStoresNothing() throws Exception {
		mvc.perform(post("/api/public/events/" + token + "/signups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"firstName":"Bot","lastName":"Bot","email":"bot@example.ch","phone":"1","consent":true,
					 "shiftIds":["%s"],"website":"http://spam.example"}""".formatted(bar)))
			.andExpect(status().isAccepted());
		assertThat(signupRows()).isZero();
		assertThat(eventMails()).isEmpty();
	}

	@Test
	void eleventhSubmissionOfAnAddressIsRejected() throws Exception {
		String many = addShift(event, "Viele", "2027-06-19T12:00:00Z", "2027-06-19T13:00:00Z", 50);
		for (int i = 0; i < 10; i++) {
			signupFrom("203.0.113.7", token, "P" + i, "Rate", "p" + i + "@example.ch", many)
				.andExpect(status().isCreated());
		}
		signupFrom("203.0.113.7", token, "P10", "Rate", "p10@example.ch", many)
			.andExpect(status().isTooManyRequests());
		assertThat(signupRows()).isEqualTo(10);
		assertThat(eventMails()).hasSize(10);
		// Another address is not affected; after 10 minutes the address may submit again.
		signupFrom("203.0.113.8", token, "Q", "Rate", "q@example.ch", many).andExpect(status().isCreated());
		clock.advance(Duration.ofMinutes(10));
		signupFrom("203.0.113.7", token, "P11", "Rate", "p11@example.ch", many).andExpect(status().isCreated());
	}

	// ---------------------------------------------------------------- 3.4 personal link

	@Test
	void personalLinkShowsAndWithdrawsEntries() throws Exception {
		signup(token, "Lea", "Helfer", "lea@example.ch", bar, abbau).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");
		assertThat(personal).hasSize(22);
		// Only the hash is stored.
		assertThat(superuser().sql("SELECT count(*) FROM event_signup_person WHERE access_token_hash = ?")
			.param(ch.clubnesh.auth.Tokens.hash(personal)).query(Long.class).single()).isEqualTo(1);

		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Sommerfest"))
			.andExpect(jsonPath("$.firstName").value("Lea"))
			.andExpect(jsonPath("$.canWithdraw").value(true))
			.andExpect(jsonPath("$.shifts.length()").value(2));

		mvc.perform(delete("/api/public/signups/" + personal + "/shifts/" + bar)).andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts.length()").value(1))
			.andExpect(jsonPath("$.shifts[0].task").value("Abbau"));
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].free").value(2));

		mvc.perform(delete("/api/public/signups/" + personal)).andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts.length()").value(0));
		assertThat(signupRows()).isZero();
		mvc.perform(get("/api/public/signups/unbekannt")).andExpect(status().isNotFound());
	}

	@Test
	void noWithdrawalAfterTheDeadline() throws Exception {
		String withDeadline = createEvent("Mit Frist", "2027-06-01T22:00:00Z");
		String kasse = addShift(withDeadline, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);
		publish(withDeadline);
		signup(publicToken(withDeadline), "Lea", "Helfer", "lea@example.ch", kasse).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");

		clock.set(Instant.parse("2027-06-02T08:00:00Z"));

		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isOk())
			.andExpect(jsonPath("$.canWithdraw").value(false))
			.andExpect(jsonPath("$.shifts[0].canWithdraw").value(false));
		mvc.perform(delete("/api/public/signups/" + personal + "/shifts/" + kasse)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Austragen ist nicht mehr möglich. Bitte melden Sie sich beim Verein."));
		mvc.perform(delete("/api/public/signups/" + personal)).andExpect(status().isConflict());
		assertThat(signupRows()).isEqualTo(1);
	}

	@Test
	void withoutDeadlineWithdrawalUntilTheShiftStarts() throws Exception {
		signup(token, "Lea", "Helfer", "lea@example.ch", bar, abbau).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");
		clock.set(Instant.parse("2027-06-19T17:00:00Z"));

		mvc.perform(delete("/api/public/signups/" + personal + "/shifts/" + bar)).andExpect(status().isConflict());
		// "All" removes only what is still open.
		mvc.perform(delete("/api/public/signups/" + personal)).andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts.length()").value(1))
			.andExpect(jsonPath("$.shifts[0].task").value("Bar"));
		assertThat(List.of(signupRows())).containsExactly(1L);
	}

}
