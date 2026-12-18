package ch.clubnesh.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/** Tasks 6.2–6.5: recording, correction period and history, guests and trainers, reports and export. */
class AttendanceTest extends IntegrationTest {

	UUID club;
	String admin;
	String trainer;
	UUID trainerId;
	String group;
	List<String> kids = new ArrayList<>();

	/** Today is Sunday 2027-01-10 (see MutableClock). */
	@BeforeEach
	void groupWithFiveKids() throws Exception {
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
		group = id(send(admin, post("/api/groups"), "{\"name\":\"Deciji Ansambl\"}"));
		trainerId = createUser("trainer@example.ch", club, Role.TRAINER);
		send(admin, post("/api/groups/" + group + "/trainers"), "{\"userId\":\"" + trainerId + "\"}");
		trainer = login("trainer@example.ch");
		for (String name : new String[] { "Ana", "Bea", "Cem", "Dan", "Eva" }) {
			String kid = id(send(admin, post("/api/members"), json("lastName", "Kind", "firstName", name)));
			send(admin, post("/api/groups/" + group + "/members"),
					"{\"memberId\":\"" + kid + "\",\"validFrom\":\"2026-01-01\"}").andExpect(status().isCreated());
			kids.add(kid);
		}
	}

	@Test
	void quickRecording() throws Exception {
		String training = training("2027-01-10");
		// A leader is not a participant.
		String leaderFunction = id(send(admin, post("/api/functions"), "{\"name\":\"Leiter\",\"leader\":true}"));
		String leader = id(send(admin, post("/api/members"), json("lastName", "Leiterin", "firstName", "Lea")));
		send(admin, post("/api/groups/" + group + "/members"), "{\"memberId\":\"" + leader + "\",\"functionId\":\""
				+ leaderFunction + "\",\"validFrom\":\"2026-01-01\"}");

		send(trainer, put("/api/trainings/" + training + "/attendance"), change("PRESENT", now()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.entries.length()").value(5));
		clock.advance(Duration.ofSeconds(20));
		for (String kid : kids.subList(0, 2)) {
			send(trainer, put("/api/trainings/" + training + "/attendance/" + kid), change("ABSENT", now()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.applied").value(true));
		}

		mvc.perform(as(get("/api/trainings/" + training + "/attendance"), trainer, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.editable").value(true))
			.andExpect(jsonPath("$.entries[*].memberId", Matchers.not(Matchers.hasItem(leader))))
			.andExpect(jsonPath("$.entries[?(@.status == 'PRESENT')].memberId",
					Matchers.containsInAnyOrder(kids.subList(2, 5).toArray())))
			.andExpect(jsonPath("$.entries[?(@.status == 'ABSENT')].memberId",
					Matchers.containsInAnyOrder(kids.subList(0, 2).toArray())));
		// The leader cannot be recorded.
		send(trainer, put("/api/trainings/" + training + "/attendance/" + leader), change("PRESENT", now()))
			.andExpect(status().isBadRequest());
	}

	@Test
	void olderRecordedAtDoesNotOverwrite() throws Exception {
		String training = training("2027-01-10");
		String url = "/api/trainings/" + training + "/attendance/" + kids.get(0);
		send(trainer, put(url), change("ABSENT", now())).andExpect(jsonPath("$.applied").value(true));
		// A queued change from an offline device, made earlier, arrives later.
		send(admin, put(url), change("PRESENT", now().minusMinutes(10)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.applied").value(false))
			.andExpect(jsonPath("$.entry.status").value("ABSENT"));
		// The same request again is idempotent.
		send(trainer, put(url), change("ABSENT", now())).andExpect(jsonPath("$.applied").value(false));
		// A newer change wins.
		send(admin, put(url), change("EXCUSED", now().plusMinutes(1))).andExpect(jsonPath("$.applied").value(true))
			.andExpect(jsonPath("$.entry.status").value("EXCUSED"));
		// Device clocks more than 5 minutes ahead are rejected.
		send(trainer, put(url), change("PRESENT", now().plusMinutes(6))).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.recordedAt").exists());
	}

	@Test
	void futureTrainingOnlyExcused() throws Exception {
		String training = training("2027-01-14");
		String url = "/api/trainings/" + training + "/attendance/" + kids.get(0);
		send(trainer, put(url), change("PRESENT", now())).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.status").value("Für künftige Trainings ist nur \"entschuldigt\" möglich."));
		send(trainer, put(url), change("EXCUSED", now())).andExpect(status().isOk());
		mvc.perform(as(get("/api/trainings/" + training + "/attendance"), trainer, club))
			.andExpect(jsonPath("$.onlyExcused").value(true));
		// Tomorrow is not "more than a day ahead".
		String tomorrow = training("2027-01-11");
		send(trainer, put("/api/trainings/" + tomorrow + "/attendance/" + kids.get(0)), change("PRESENT", now()))
			.andExpect(status().isOk());
	}

	@Test
	void cancelledTrainingHasNoRecording() throws Exception {
		String training = training("2027-01-10");
		send(trainer, post("/api/trainings/" + training + "/cancel"), "{\"reason\":\"Halle belegt\"}")
			.andExpect(status().isOk());
		send(trainer, put("/api/trainings/" + training + "/attendance/" + kids.get(0)), change("PRESENT", now()))
			.andExpect(status().isConflict());
		send(trainer, put("/api/trainings/" + training + "/attendance"), change("PRESENT", now()))
			.andExpect(status().isConflict());
	}

	@Test
	void lateCorrectionByTrainer() throws Exception {
		String old = training("2026-12-21");
		String url = "/api/trainings/" + old + "/attendance/" + kids.get(0);
		send(trainer, put(url), change("PRESENT", now())).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("CORRECTION_PERIOD_OVER"))
			.andExpect(jsonPath("$.detail", Matchers.containsString("Vereinsadmin")));
		mvc.perform(as(get("/api/trainings/" + old + "/attendance"), trainer, club))
			.andExpect(jsonPath("$.editable").value(false));
		// The admin may still correct.
		send(admin, put(url), change("PRESENT", now())).andExpect(status().isOk());
		// 14 days back is still allowed for the trainer (by training date, not device time).
		String limit = training("2026-12-27");
		send(trainer, put("/api/trainings/" + limit + "/attendance/" + kids.get(0)), change("PRESENT", now()))
			.andExpect(status().isOk());
	}

	@Test
	void whoChanged() throws Exception {
		String training = training("2027-01-10");
		String url = "/api/trainings/" + training + "/attendance/" + kids.get(0);
		send(trainer, put(url), change("PRESENT", now()));
		clock.advance(Duration.ofMinutes(3));
		send(admin, put(url), change("ABSENT", now()));

		mvc.perform(as(get("/api/trainings/" + training + "/attendance"), admin, club))
			.andExpect(jsonPath("$.entries[?(@.memberId == '" + kids.get(0) + "')].recordedBy")
				.value(Matchers.contains("admin@example.ch")))
			.andExpect(jsonPath("$.entries[?(@.memberId == '" + kids.get(0) + "')].updatedAt").exists());
		mvc.perform(as(get(url + "/history"), admin, club))
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].userEmail").value("admin@example.ch"))
			.andExpect(jsonPath("$[0].oldStatus").value("PRESENT"))
			.andExpect(jsonPath("$[0].newStatus").value("ABSENT"))
			.andExpect(jsonPath("$[1].userEmail").value("trainer@example.ch"));
	}

	@Test
	void trialTraining() throws Exception {
		String training = training("2027-01-10");
		String guest = id(send(trainer, post("/api/trainings/" + training + "/guests"),
				json("name", "Lea Muster", "phone", "+41 79 123 45 67")).andExpect(status().isCreated()));
		send(trainer, put("/api/trainings/" + training + "/trainers"), "{\"userIds\":[\"" + trainerId + "\"]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[0].email").value("trainer@example.ch"));

		mvc.perform(as(get("/api/trainings/" + training + "/attendance"), trainer, club))
			.andExpect(jsonPath("$.guests[*].name", Matchers.contains("Lea Muster")))
			.andExpect(jsonPath("$.trainers[*].email", Matchers.contains("trainer@example.ch")));
		mvc.perform(as(get("/api/members").param("q", "Muster"), admin, club))
			.andExpect(jsonPath("$.length()").value(0));

		mvc.perform(as(delete("/api/trainings/" + training + "/guests/" + guest), trainer, club))
			.andExpect(status().isNoContent());
	}

	@Test
	void trainerOfOtherGroupIsForbidden() throws Exception {
		String other = id(send(admin, post("/api/groups"), "{\"name\":\"Andere\"}"));
		String training = id(send(admin, post("/api/groups/" + other + "/trainings"),
				"{\"date\":\"2027-01-10\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}"));
		mvc.perform(as(get("/api/trainings/" + training + "/attendance"), trainer, club))
			.andExpect(status().isForbidden());
		mvc.perform(as(get("/api/groups/" + other + "/attendance-report").param("from", "2027-01-01")
			.param("to", "2027-01-31"), trainer, club)).andExpect(status().isForbidden());
	}

	@Test
	void rateIsCalculated() throws Exception {
		// 20 trainings held, one cancelled (does not count), one in the future (not held yet).
		LocalDate day = LocalDate.of(2026, 8, 18);
		for (int i = 0; i < 20; i++) {
			String t = training(day.plusWeeks(i).toString());
			send(admin, put("/api/trainings/" + t + "/attendance/" + kids.get(0)),
					change(i < 15 ? "PRESENT" : "ABSENT", now()));
		}
		String cancelled = training("2027-01-05");
		send(admin, post("/api/trainings/" + cancelled + "/cancel"), "{\"reason\":\"Halle belegt\"}");
		training("2027-01-20");

		mvc.perform(as(get("/api/groups/" + group + "/attendance-report").param("from", "2026-08-01")
			.param("to", "2027-01-31"), trainer, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.trainings").value(20))
			.andExpect(jsonPath("$.members.length()").value(5))
			.andExpect(jsonPath("$.members[?(@.memberId == '" + kids.get(0) + "')].rate").value(Matchers.contains(75)))
			.andExpect(jsonPath("$.members[?(@.memberId == '" + kids.get(0) + "')].absent").value(Matchers.contains(5)))
			.andExpect(jsonPath("$.members[?(@.memberId == '" + kids.get(1) + "')].notRecorded")
				.value(Matchers.contains(20)));
	}

	@Test
	void memberInTwoGroups() throws Exception {
		String second = id(send(admin, post("/api/groups"), "{\"name\":\"Rekreativni Ansambl\"}"));
		send(admin, post("/api/groups/" + second + "/members"),
				"{\"memberId\":\"" + kids.get(0) + "\",\"validFrom\":\"2026-01-01\"}");
		String t1 = training("2027-01-05");
		String t2 = id(send(admin, post("/api/groups/" + second + "/trainings"),
				"{\"date\":\"2027-01-07\",\"startTime\":\"19:00\",\"endTime\":\"20:30\"}"));
		send(admin, put("/api/trainings/" + t1 + "/attendance/" + kids.get(0)), change("PRESENT", now()));
		send(admin, put("/api/trainings/" + t2 + "/attendance/" + kids.get(0)), change("EXCUSED", now()));

		mvc.perform(as(get("/api/members/" + kids.get(0) + "/attendance").param("from", "2027-01-01")
			.param("to", "2027-01-31"), admin, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.trainings[*].groupName", Matchers.contains("Deciji Ansambl", "Rekreativni Ansambl")))
			.andExpect(jsonPath("$.trainings[*].date", Matchers.contains("2027-01-05", "2027-01-07")))
			.andExpect(jsonPath("$.trainings[*].status", Matchers.contains("PRESENT", "EXCUSED")));
		mvc.perform(as(get("/api/members/" + kids.get(0) + "/attendance").param("from", "2027-01-01")
			.param("to", "2027-01-31"), trainer, club)).andExpect(status().isForbidden());
	}

	@Test
	void exportForAnnualReport() throws Exception {
		String t1 = training("2026-03-03");
		String t2 = training("2026-11-10");
		training("2025-12-30");
		send(admin, put("/api/trainings/" + t1 + "/attendance/" + kids.get(0)), change("PRESENT", now()));
		send(admin, put("/api/trainings/" + t2 + "/attendance/" + kids.get(0)), change("ABSENT", now()));
		send(admin, put("/api/trainings/" + t2 + "/attendance/" + kids.get(1)), change("EXCUSED", now()));

		String csv = new String(mvc.perform(as(get("/api/groups/" + group + "/attendance-export")
			.param("from", "2026-01-01").param("to", "2026-12-31"), trainer, club))
			.andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);

		List<String> lines = csv.lines().toList();
		assertThat(lines.getFirst()).isEqualTo("\uFEFFNr,Name,Jahrgang,03.03.2026,10.11.2026,Anwesend,Entschuldigt,Abwesend,Quote %");
		assertThat(lines).hasSize(6);
		assertThat(lines.get(1)).contains("Kind Ana,,A,U,1,0,1,50");
		assertThat(lines.get(2)).contains("Kind Bea,,,E,0,1,0,0");
	}

	// ---------------------------------------------------------------- helpers

	private String training(String date) throws Exception {
		return id(send(admin, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"" + date + "\",\"startTime\":\"18:00\",\"endTime\":\"19:30\"}")
			.andExpect(status().isCreated()));
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
	}

	private static String change(String status, OffsetDateTime recordedAt) {
		return json("status", status, "recordedAt", recordedAt.toString());
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
