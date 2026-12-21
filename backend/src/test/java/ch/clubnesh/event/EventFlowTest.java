package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;

/**
 * Task 8.1: the whole flow through the HTTP API, from creating the event to the retention run.
 */
class EventFlowTest extends EventTestSupport {

	@Autowired
	EventRetentionJob job;

	@Test
	void fromCreationToRetention() throws Exception {
		// Admin: event with two shifts, a draft is not public yet.
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);
		String kasse = addShift(event, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 1);
		String token = publicToken(event);
		mvc.perform(get("/api/public/events/" + token)).andExpect(status().isNotFound());
		publish(event);
		mvc.perform(get("/api/public/events/" + token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.clubName").value("Tanzverein Muster"))
			.andExpect(jsonPath("$.shifts[0].free").value(2))
			.andExpect(jsonPath("$.shifts[1].free").value(1));

		// Public: sign up until both shifts are full.
		signup(token, "Lea", "Helfer", "lea@example.ch", bar, kasse).andExpect(status().isCreated());
		signup(token, "Ben", "Helfer", "ben@example.ch", bar).andExpect(status().isCreated());
		mvc.perform(get("/api/public/events/" + token))
			.andExpect(jsonPath("$.shifts[0].free").value(0))
			.andExpect(jsonPath("$.shifts[0].open").value(false))
			.andExpect(jsonPath("$.shifts[1].free").value(0));
		signup(token, "Cem", "Spät", "cem@example.ch", bar)
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.fullShiftIds[0]").value(bar));
		assertThat(signupRows()).isEqualTo(3);

		// Lea withdraws from the cash desk via the personal link; the place is free again.
		String personal = personalToken("lea@example.ch");
		mvc.perform(delete("/api/public/signups/" + personal + "/shifts/" + kasse))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts.length()").value(1))
			.andExpect(jsonPath("$.shifts[0].shiftId").value(bar));
		signup(token, "Cem", "Spät", "cem@example.ch", kasse).andExpect(status().isCreated());

		String detail = detail(event);
		assertThat((Integer) JsonPath.read(detail, "$.taken")).isEqualTo(3);
		assertThat((Integer) JsonPath.read(detail, "$.needed")).isEqualTo(3);
		assertThat(detail).contains("lea@example.ch", "ben@example.ch", "cem@example.ch");

		// Admin cancels: one mail per person, the public page shows the cancellation and takes no more entries.
		setStatus(event, "CANCELLED").andExpect(status().isOk());
		mvc.perform(get("/api/public/events/" + token))
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.acceptsSignups").value(false));
		signup(token, "Dora", "Neu", "dora@example.ch", bar).andExpect(status().isConflict());
		mvc.perform(delete("/api/public/signups/" + personal)).andExpect(status().isConflict());
		setStatus(event, "PUBLISHED").andExpect(status().isConflict());

		assertThat(eventMails()).containsExactly(
				"EVENT_CANCELLED ben@example.ch",
				"EVENT_CANCELLED cem@example.ch",
				"EVENT_CANCELLED lea@example.ch",
				"EVENT_SIGNUP_CONFIRMATION ben@example.ch",
				"EVENT_SIGNUP_CONFIRMATION cem@example.ch",
				"EVENT_SIGNUP_CONFIRMATION lea@example.ch");
		assertThat(superuser().sql("""
				SELECT count(*) FROM mail_outbox WHERE kind LIKE 'EVENT_%' AND (priority <> 1 OR reply_to <> ?)""")
			.param(CONTACT).query(Long.class).single()).isZero();

		// Retention: 90 days after the end the personal data is gone, the numbers stay.
		clock.set(Instant.parse("2027-09-18T01:00:00Z"));
		job.run();
		admin = login("admin@example.ch");
		detail = detail(event);
		assertThat((String) JsonPath.read(detail, "$.purgedAt")).isNotNull();
		assertThat((Integer) JsonPath.read(detail, "$.taken")).isEqualTo(3);
		// Check the full phone number and the field itself: a bare "079" also occurs in random ids and tokens.
		assertThat(detail).doesNotContain("lea@example.ch", "ben@example.ch", "cem@example.ch", "Helfer", "079 123 45 67");
		assertThat(JsonPath.<List<Object>>read(detail, "$.shifts[*].signups[*].phone")).hasSize(3)
			.containsOnlyNulls();
		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isNotFound());
		assertThat(superuser().sql("SELECT count(*) FROM event_signup WHERE club_id = ? AND email IS NOT NULL")
			.param(club).query(Long.class).single()).isZero();
	}

}
