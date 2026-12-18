package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;

/**
 * Tasks 2.3, 2.4 and 2.5: admin-only API, occupancy with member mark, entries by hand and the CSV export (spec
 * "Besetzungsübersicht", "Einträge von Hand bearbeiten", "Export der Helferliste").
 */
class EventAdminTest extends EventTestSupport {

	@Test
	void trainerAndTreasurerHaveNoAccess() throws Exception {
		String event = createEvent("Sommerfest");
		createUser("trainer@example.ch", club, Role.TRAINER);
		createUser("kassier@example.ch", club, Role.TREASURER);
		for (String user : List.of("trainer@example.ch", "kassier@example.ch")) {
			String token = login(user);
			mvc.perform(as(get("/api/events"), token, club)).andExpect(status().isForbidden());
			mvc.perform(as(get("/api/events/" + event), token, club)).andExpect(status().isForbidden());
			mvc.perform(as(get("/api/events/" + event + "/signups.csv"), token, club)).andExpect(status().isForbidden());
		}
	}

	@Test
	void eventOfAnotherClubIsNotFound() throws Exception {
		String event = createEvent("Sommerfest");
		UUID other = createClub("andere");
		createUser("admin-b@example.ch", other, Role.ADMIN);
		String b = login("admin-b@example.ch");

		mvc.perform(as(get("/api/events/" + event), b, other)).andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Anlass nicht gefunden."));
		mvc.perform(as(get("/api/events"), b, other)).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
	}

	@Test
	void listShowsTotalOccupancyAndDetailMarksMembers() throws Exception {
		superuser().sql("""
				INSERT INTO member (club_id, number, first_name, last_name, email) VALUES (?, 1, 'Ana', 'Mitglied', 'Ana@Example.ch')""")
			.param(club).update();
		UUID kid = superuser().sql("""
				INSERT INTO member (club_id, number, first_name, last_name) VALUES (?, 2, 'Kim', 'Kind') RETURNING id""")
			.param(club).query(UUID.class).single();
		superuser().sql("INSERT INTO guardian (club_id, member_id, position, name, email) VALUES (?, ?, 1, 'Mama', 'mama@example.ch')")
			.params(club, kid).update();
		String event = createEvent("Sommerfest");
		String kasse = addShift(event, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 3);
		publish(event);
		String token = publicToken(event);
		signup(token, "Ana", "Mitglied", "ana@example.ch", kasse).andExpect(status().isCreated());
		clock.advance(java.time.Duration.ofMinutes(1));
		signup(token, "Mama", "Kind", "mama@example.ch", kasse).andExpect(status().isCreated());

		mvc.perform(as(get("/api/events"), admin, club)).andExpect(jsonPath("$[0].taken").value(2))
			.andExpect(jsonPath("$[0].needed").value(3));
		String detail = detail(event);
		assertThat((Integer) JsonPath.read(detail, "$.shifts[0].taken")).isEqualTo(2);
		assertThat((String) JsonPath.read(detail, "$.shifts[0].signups[0].memberName")).isEqualTo("Ana Mitglied");
		assertThat((String) JsonPath.read(detail, "$.shifts[0].signups[0].memberMatch")).isEqualTo("MEMBER");
		assertThat((String) JsonPath.read(detail, "$.shifts[0].signups[0].phone")).isEqualTo("079 123 45 67");
		assertThat((String) JsonPath.read(detail, "$.shifts[0].signups[1].memberName")).isEqualTo("Kim Kind");
		assertThat((String) JsonPath.read(detail, "$.shifts[0].signups[1].memberMatch")).isEqualTo("GUARDIAN");

		// A changed member e-mail is visible at once, nothing is stored.
		superuser().sql("UPDATE member SET email = 'neu@example.ch' WHERE number = 1 AND club_id = ?").param(club).update();
		assertThat((Object) JsonPath.read(detail(event), "$.shifts[0].signups[0].memberId")).isNull();
	}

	@Test
	void entryByPhoneCountsWithoutMail() throws Exception {
		String event = createEvent("Sommerfest");
		String aufbau = addShift(event, "Aufbau", "2027-06-19T10:00:00Z", "2027-06-19T12:00:00Z", 2);

		send(admin, post("/api/events/" + event + "/shifts/" + aufbau + "/signups"),
				json("firstName", "Tom", "lastName", "Telefon", "phone", "079 000 00 00", "sendMail", true))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.shifts[0].taken").value(1))
			.andExpect(jsonPath("$.shifts[0].signups[0].source").value("ADMIN"));

		assertThat(eventMails()).isEmpty();
		send(admin, post("/api/events/" + event + "/shifts/" + aufbau + "/signups"), json("firstName", "Ohne"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.email").exists());
	}

	@Test
	void entryWithMailOnlyWhenChosen() throws Exception {
		String event = createEvent("Sommerfest");
		String aufbau = addShift(event, "Aufbau", "2027-06-19T10:00:00Z", "2027-06-19T12:00:00Z", 2);
		String path = "/api/events/" + event + "/shifts/" + aufbau + "/signups";

		send(admin, post(path), json("firstName", "Ohne", "lastName", "Mail", "email", "ohne@example.ch"))
			.andExpect(status().isCreated());
		send(admin, post(path), json("firstName", "Mit", "lastName", "Mail", "email", "mit@example.ch", "sendMail", true))
			.andExpect(status().isCreated());
		send(admin, post(path), json("firstName", "Zu", "lastName", "Viel", "phone", "1"))
			.andExpect(status().isConflict());

		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_CONFIRMATION mit@example.ch");
	}

	@Test
	void removingAnEntryFreesThePlaceAndMailsUnlessDeselected() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);
		publish(event);
		String token = publicToken(event);
		signup(token, "Ana", "Helfer", "ana@example.ch", bar).andExpect(status().isCreated());
		signup(token, "Ben", "Helfer", "ben@example.ch", bar).andExpect(status().isCreated());
		superuser().sql("DELETE FROM mail_outbox").update();
		String detail = detail(event);
		String ana = JsonPath.read(detail, "$.shifts[0].signups[0].id");
		String ben = JsonPath.read(detail, "$.shifts[0].signups[1].id");

		mvc.perform(as(delete("/api/events/" + event + "/signups/" + ana), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts[0].taken").value(1));
		mvc.perform(as(delete("/api/events/" + event + "/signups/" + ben).param("notify", "false"), admin, club))
			.andExpect(status().isOk()).andExpect(jsonPath("$.shifts[0].taken").value(0));

		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_REMOVED ana@example.ch");
		mvc.perform(get("/api/public/events/" + token)).andExpect(jsonPath("$.shifts[0].free").value(2));
	}

	@Test
	void csvHasHeaderAndOneRowPerEntrySortedByShiftAndName() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 6);
		String aufbau = addShift(event, "Aufbau", "2027-06-19T10:00:00Z", "2027-06-19T12:00:00Z", 6);
		for (String last : List.of("Zeller", "Amrein", "Meier", "Bucher", "Keller", "Huber")) {
			for (String shift : List.of(bar, aufbau)) {
				send(admin, post("/api/events/" + event + "/shifts/" + shift + "/signups"),
						json("firstName", "Eva", "lastName", last, "phone", "079 1"))
					.andExpect(status().isCreated());
			}
		}

		var response = mvc.perform(as(get("/api/events/" + event + "/signups.csv"), admin, club))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("Helfer-Sommerfest.csv")))
			.andReturn().getResponse();
		String csv = new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);

		assertThat(csv).startsWith("\uFEFFSchicht,Beginn,Ende,Vorname,Nachname,E-Mail,Telefon,Bemerkung,Mitglied");
		List<String> rows = csv.lines().skip(1).toList();
		assertThat(rows).hasSize(12);
		assertThat(rows.get(0)).startsWith("Aufbau,19.06.2027 12:00,19.06.2027 14:00,Eva,Amrein,");
		assertThat(rows.get(5)).startsWith("Aufbau,").contains("Zeller");
		assertThat(rows.get(6)).startsWith("Bar,19.06.2027 18:00,19.06.2027 21:00,Eva,Amrein,");
		assertThat(rows.get(11)).startsWith("Bar,").contains(",Zeller,", ",nein,");
	}

}
