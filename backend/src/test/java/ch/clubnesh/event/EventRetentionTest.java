package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;

/** Task 5.1: helper data is deleted 90 days after the end of the event; the numbers stay. */
class EventRetentionTest extends EventTestSupport {

	@Autowired
	EventRetentionJob job;

	@Test
	void personalDataIsRemovedAfterTheRetentionPeriod() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		String token = publicToken(event);
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isCreated());
		send(admin, post("/api/events/" + event + "/shifts/" + bar + "/signups"),
				json("firstName", "Tom", "lastName", "Telefon", "phone", "079 000 00 00", "comment", "bringt Kuchen"))
			.andExpect(status().isCreated());
		String other = createEvent("Später");
		String kasse = addShift(other, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		superuser().sql("UPDATE event SET ends_at = '2027-09-30T22:00:00Z' WHERE id = ?::uuid").param(other).update();
		publish(other);
		signup(publicToken(other), "Max", "Bleibt", "max@example.ch", kasse).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");

		// Exactly 90 days after the end nothing happens yet.
		clock.set(Instant.parse("2027-09-17T22:00:00Z"));
		job.run();
		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isOk());

		clock.set(Instant.parse("2027-09-18T01:00:00Z"));
		job.run();
		admin = login("admin@example.ch");

		String detail = detail(event);
		assertThat((String) JsonPath.read(detail, "$.purgedAt")).isNotNull();
		assertThat((Integer) JsonPath.read(detail, "$.shifts[0].taken")).isEqualTo(2);
		assertThat(detail).doesNotContain("Lea", "lea@example.ch", "Tom", "079 000 00 00", "Kuchen");
		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isNotFound());
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].taken").value(2));
		assertThat(superuser().sql("SELECT count(*) FROM event_signup_person WHERE event_id = ?::uuid").param(event)
			.query(Long.class).single()).isZero();
		assertThat(superuser().sql("SELECT count(*) FROM public_event_link WHERE kind = 'PERSON' AND club_id = ?")
			.param(club).query(Long.class).single()).isEqualTo(1);
		// The other event is not due yet.
		assertThat(detail(other)).contains("max@example.ch");
		assertThat((Object) JsonPath.read(detail(other), "$.purgedAt")).isNull();
	}

}
