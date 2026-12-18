package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

/**
 * Tasks 2.1, 2.2 and 2.6: events, status, links and shifts (spec "Anlässe verwalten", "Status eines Anlasses",
 * "Schichten verwalten", "Mehrsprachige und protokollierte Aktionen").
 */
class EventManagementTest extends EventTestSupport {

	@Test
	void newEventIsADraftInTheList() throws Exception {
		String event = createEvent("Sommerfest");

		mvc.perform(as(get("/api/events"), admin, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].id").value(event))
			.andExpect(jsonPath("$[0].status").value("DRAFT"))
			.andExpect(jsonPath("$[0].taken").value(0));
		String detail = detail(event);
		assertThat((String) JsonPath.read(detail, "$.publicToken")).hasSize(22);
		assertThat((String) JsonPath.read(detail, "$.publicUrl")).endsWith("/e/" + JsonPath.read(detail, "$.publicToken"));
	}

	@Test
	void endBeforeStartIsRejectedAtTheEndField() throws Exception {
		send(admin, post("/api/events"), json("title", "Fest", "startsAt", "2027-06-19T12:00:00Z", "endsAt",
				"2027-06-19T11:00:00Z"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.endsAt").value("Das Ende muss nach dem Beginn liegen."));
		send(admin, post("/api/events"), json("startsAt", "2027-06-19T12:00:00Z"))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.title").exists())
			.andExpect(jsonPath("$.errors.endsAt").exists());
	}

	@Test
	void updateChangesTheEvent() throws Exception {
		String event = createEvent("Sommerfest");
		send(admin, put("/api/events/" + event), json("title", "Herbstfest", "startsAt", "2027-09-18T12:00:00Z",
				"endsAt", "2027-09-18T20:00:00Z", "signupDeadline", "2027-09-10T20:00:00Z"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.title").value("Herbstfest"))
			.andExpect(jsonPath("$.location").doesNotExist());
	}

	@Test
	void publishingNeedsAShift() throws Exception {
		String event = createEvent("Sommerfest");
		String token = publicToken(event);

		setStatus(event, "PUBLISHED").andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Bitte zuerst mindestens eine Schicht anlegen."));
		mvc.perform(get("/api/public/events/" + token)).andExpect(status().isNotFound());

		addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		mvc.perform(get("/api/public/events/" + token)).andExpect(status().isOk())
			.andExpect(jsonPath("$.acceptsSignups").value(true));
	}

	@Test
	void statusChangesAndCancelledIsFinal() throws Exception {
		String event = createEvent("Sommerfest");
		addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		setStatus(event, "CLOSED").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
		setStatus(event, "PUBLISHED").andExpect(status().isOk());
		setStatus(event, "CANCELLED").andExpect(status().isOk());

		setStatus(event, "PUBLISHED").andExpect(status().isConflict());
		setStatus(event, "DRAFT").andExpect(status().isConflict());
		setStatus(event, "UNSINN").andExpect(status().isBadRequest());
		mvc.perform(get("/api/public/events/" + publicToken(event))).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.acceptsSignups").value(false));
	}

	@Test
	void renewedLinkInvalidatesTheOldOne() throws Exception {
		String event = createEvent("Sommerfest");
		addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		String old = publicToken(event);

		String renewed = JsonPath.read(send(admin, post("/api/events/" + event + "/token"), "")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.publicToken");

		assertThat(renewed).isNotEqualTo(old);
		mvc.perform(get("/api/public/events/" + old)).andExpect(status().isNotFound());
		mvc.perform(get("/api/public/events/" + renewed)).andExpect(status().isOk());
	}

	@Test
	void deletingRemovesShiftsSignupsAndLinks() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		String token = publicToken(event);
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");

		mvc.perform(as(delete("/api/events/" + event), admin, club)).andExpect(status().isNoContent());

		mvc.perform(get("/api/public/events/" + token)).andExpect(status().isNotFound());
		mvc.perform(get("/api/public/signups/" + personal)).andExpect(status().isNotFound());
		for (String table : List.of("event", "event_shift", "event_signup", "event_signup_person",
				"public_event_link")) {
			assertThat(superuser().sql("SELECT count(*) FROM " + table + " WHERE club_id = ?").param(club)
				.query(Long.class).single()).as(table).isZero();
		}
	}

	@Test
	void shiftStartsEmptyAndCanBeEditedAndOrdered() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		String kasse = addShift(event, "Kasse", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 2);

		String detail = detail(event);
		assertThat((Integer) JsonPath.read(detail, "$.shifts[0].taken")).isZero();
		assertThat((Integer) JsonPath.read(detail, "$.shifts[0].needed")).isEqualTo(4);
		assertThat((String) JsonPath.read(detail, "$.shifts[0].task")).isEqualTo("Bar");

		send(admin, put("/api/events/" + event + "/shifts/" + bar), json("task", "Bar & Grill", "startsAt",
				"2027-06-19T16:00:00Z", "endsAt", "2027-06-19T19:30:00Z", "needed", 5))
			.andExpect(status().isOk()).andExpect(jsonPath("$.needed").value(5));
		send(admin, put("/api/events/" + event + "/shift-order"), "{\"shiftIds\":[\"" + kasse + "\",\"" + bar + "\"]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.shifts[0].task").value("Kasse"))
			.andExpect(jsonPath("$.shifts[1].task").value("Bar & Grill"));
		send(admin, put("/api/events/" + event + "/shift-order"), "{\"shiftIds\":[\"" + kasse + "\"]}")
			.andExpect(status().isBadRequest());
		send(admin, post("/api/events/" + event + "/shifts"), json("task", "Abbau", "startsAt", "2027-06-19T21:00:00Z",
				"endsAt", "2027-06-19T22:00:00Z", "needed", 0))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.needed").exists());
	}

	@Test
	void neededCannotFallBelowTheSignups() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		String token = publicToken(event);
		for (String name : List.of("Ana", "Ben", "Cem")) {
			signup(token, name, "Helfer", name.toLowerCase() + "@example.ch", bar).andExpect(status().isCreated());
		}

		send(admin, put("/api/events/" + event + "/shifts/" + bar), json("task", "Bar", "startsAt",
				"2027-06-19T16:00:00Z", "endsAt", "2027-06-19T19:00:00Z", "needed", 2))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.needed").value(
					"Es sind bereits 3 Personen eingetragen. Die Anzahl kann nicht tiefer sein."));
		send(admin, put("/api/events/" + event + "/shifts/" + bar), json("task", "Bar", "startsAt",
				"2027-06-19T16:00:00Z", "endsAt", "2027-06-19T19:00:00Z", "needed", 3))
			.andExpect(status().isOk());
	}

	@Test
	void deletingAnOccupiedShiftMailsEachHelper() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		String abbau = addShift(event, "Abbau", "2027-06-19T21:00:00Z", "2027-06-19T22:00:00Z", 4);
		publish(event);
		String token = publicToken(event);
		signup(token, "Ana", "Helfer", "ana@example.ch", bar, abbau).andExpect(status().isCreated());
		signup(token, "Ben", "Helfer", "ben@example.ch", bar).andExpect(status().isCreated());
		superuser().sql("DELETE FROM mail_outbox").update();

		mvc.perform(as(delete("/api/events/" + event + "/shifts/" + bar), admin, club)).andExpect(status().isNoContent());

		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_REMOVED ana@example.ch",
				"EVENT_SIGNUP_REMOVED ben@example.ch");
		String detail = detail(event);
		assertThat((List<?>) JsonPath.read(detail, "$.shifts")).hasSize(1);
		assertThat((Integer) JsonPath.read(detail, "$.taken")).isEqualTo(1);
	}

	@Test
	void sensitiveActionsAreAudited() throws Exception {
		String event = createEvent("Sommerfest");
		String bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		publish(event);
		setStatus(event, "CLOSED");
		send(admin, post("/api/events/" + event + "/token"), "");
		String added = send(admin, post("/api/events/" + event + "/shifts/" + bar + "/signups"),
				json("firstName", "Tom", "lastName", "Telefon", "phone", "079 000 00 00"))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String signupId = JsonPath.read(added, "$.shifts[0].signups[0].id");
		mvc.perform(as(delete("/api/events/" + event + "/signups/" + signupId), admin, club)).andExpect(status().isOk());
		setStatus(event, "CANCELLED");
		mvc.perform(as(delete("/api/events/" + event), admin, club)).andExpect(status().isNoContent());

		var rows = superuser().sql("""
				SELECT action || ' ' || user_email || ' ' || target || ' ' || (details->>'title') FROM audit_event
				WHERE club_id = ? AND action LIKE 'EVENT_%' ORDER BY created_at, action""")
			.param(club).query(String.class).list();
		assertThat(rows).extracting(r -> r.substring(0, r.indexOf(' '))).containsExactlyInAnyOrder("EVENT_PUBLISHED",
				"EVENT_CLOSED", "EVENT_LINK_RENEWED", "EVENT_SIGNUP_ADDED", "EVENT_SIGNUP_REMOVED", "EVENT_CANCELLED",
				"EVENT_DELETED");
		assertThat(rows).allSatisfy(r -> assertThat(r).contains("admin@example.ch", event, "Sommerfest"));
	}

}
