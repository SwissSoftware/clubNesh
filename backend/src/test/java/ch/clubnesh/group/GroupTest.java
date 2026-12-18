package ch.clubnesh.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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

/** Tasks 5.2–5.4: groups, functions, memberships, trainers and what trainers see. */
class GroupTest extends IntegrationTest {

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void organizationGroupWithoutTrainings() throws Exception {
		String sponsors = id(send(admin, post("/api/groups"), "{\"name\":\"Sponsoren\",\"type\":\"ORGANIZATION\"}")
			.andExpect(status().isCreated()));
		send(admin, post("/api/groups/" + sponsors + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2027-01-11","validTo":"2027-06-30"}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.groupId").value("Organisationsgruppen haben keine Trainings."));
		send(admin, post("/api/groups/" + sponsors + "/trainings"),
				"{\"date\":\"2027-01-12\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}")
			.andExpect(status().isBadRequest());

		// A training group with a training: only that one appears in the overview.
		String u12 = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		send(admin, post("/api/groups/" + u12 + "/trainings"),
				"{\"date\":\"2027-01-12\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}").andExpect(status().isCreated());
		mvc.perform(as(get("/api/trainings/upcoming"), admin, club))
			.andExpect(jsonPath("$[*].groupName", Matchers.contains("U12")));
		// A group with trainings cannot become an organization group.
		send(admin, put("/api/groups/" + u12), "{\"name\":\"U12\",\"type\":\"ORGANIZATION\"}")
			.andExpect(status().isBadRequest());
	}

	@Test
	void leaderOfADanceGroup() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"1. Ansambl\"}"));
		String leaderFunction = id(send(admin, post("/api/functions"), "{\"name\":\"Umetnicki Rukovodilac\",\"leader\":true}"));
		String leader = member("Leiter", "Lena");
		String dancer = member("Tanz", "Tim");
		send(admin, post("/api/groups/" + group + "/members"),
				"{\"memberId\":\"" + leader + "\",\"functionId\":\"" + leaderFunction + "\"}").andExpect(status().isCreated());
		send(admin, post("/api/groups/" + group + "/members"), "{\"memberId\":\"" + dancer + "\"}");

		mvc.perform(as(get("/api/groups/" + group), admin, club))
			.andExpect(jsonPath("$.group.leaders", Matchers.contains("Lena Leiter")))
			.andExpect(jsonPath("$.leaders[*].memberId", Matchers.contains(leader)))
			.andExpect(jsonPath("$.leaders[0].function").value("Umetnicki Rukovodilac"))
			.andExpect(jsonPath("$.participants[*].memberId", Matchers.contains(dancer)));
	}

	@Test
	void trainerAddsNewChild() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		String trainer = trainerOf(group, "trainer@example.ch");
		String child = member("Muster", "Mia");

		send(trainer, post("/api/groups/" + group + "/members"), "{\"memberId\":\"" + child + "\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.validFrom").value("2027-01-10"));
		mvc.perform(as(get("/api/groups/" + group), trainer, club))
			.andExpect(jsonPath("$.participants[*].memberId", Matchers.contains(child)));
		// Not before today.
		mvc.perform(as(get("/api/groups/" + group).param("date", "2027-01-09"), trainer, club))
			.andExpect(jsonPath("$.participants.length()").value(0));
	}

	@Test
	void leavingAGroup() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		String trainer = trainerOf(group, "trainer@example.ch");
		String child = member("Muster", "Mia");
		String membership = id(send(admin, post("/api/groups/" + group + "/members"),
				"{\"memberId\":\"" + child + "\",\"validFrom\":\"2026-08-01\"}"));

		mvc.perform(as(delete("/api/groups/" + group + "/members/" + membership), trainer, club))
			.andExpect(status().isNoContent());

		// Gone from today on, still a member for past trainings.
		mvc.perform(as(get("/api/groups/" + group), trainer, club)).andExpect(jsonPath("$.participants.length()").value(0));
		mvc.perform(as(get("/api/groups/" + group).param("date", "2026-12-01"), trainer, club))
			.andExpect(jsonPath("$.participants[*].memberId", Matchers.contains(child)));
		assertThat(superuser().sql("SELECT valid_to::text FROM group_membership").query(String.class).single())
			.isEqualTo("2027-01-09");
	}

	@Test
	void archivedGroupKeepsItsPast() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"U12 Saison 2026\"}"));
		send(admin, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-01-05\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}");
		send(admin, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-01-12\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}");

		send(admin, post("/api/groups/" + group + "/archive"), "").andExpect(jsonPath("$.archivedAt").isNotEmpty());

		mvc.perform(as(get("/api/groups/" + group + "/trainings").param("from", "2027-01-01").param("to", "2027-12-31"),
				admin, club)).andExpect(jsonPath("$[*].date", Matchers.contains("2027-01-05")));
		mvc.perform(as(get("/api/groups"), admin, club)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(as(get("/api/groups").param("archived", "true"), admin, club)).andExpect(jsonPath("$.length()").value(1));
		send(admin, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-02-02\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}").andExpect(status().isConflict());
	}

	// ---------------------------------------------------------------- 5.3

	@Test
	void secondTrainer() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		String first = trainerOf(group, "eins@example.ch");
		String second = trainerOf(group, "zwei@example.ch");
		for (String trainer : new String[] { first, second }) {
			mvc.perform(as(get("/api/groups"), trainer, club)).andExpect(jsonPath("$[*].name", Matchers.contains("U12")));
		}
		mvc.perform(as(get("/api/groups/" + group), admin, club)).andExpect(jsonPath("$.group.trainers.length()").value(2));

		// Only users with the trainer role can be assigned.
		UUID treasurer = createUser("kassier@example.ch", club, Role.TREASURER);
		send(admin, post("/api/groups/" + group + "/trainers"), "{\"userId\":\"" + treasurer + "\"}")
			.andExpect(status().isBadRequest());
	}

	@Test
	void leaderOfTwoGroups() throws Exception {
		String leaderFunction = id(send(admin, post("/api/functions"), "{\"name\":\"Leiter\",\"leader\":true}"));
		String a = id(send(admin, post("/api/groups"), "{\"name\":\"Deciji Ansambl\"}"));
		String b = id(send(admin, post("/api/groups"), "{\"name\":\"Pripremni Ansambl\"}"));
		id(send(admin, post("/api/groups"), "{\"name\":\"1. Ansambl\"}"));
		String leader = id(send(admin, post("/api/members"),
				"{\"lastName\":\"Leiter\",\"firstName\":\"Lena\",\"email\":\"lena@example.ch\"}"));
		for (String g : new String[] { a, b }) {
			send(admin, post("/api/groups/" + g + "/members"),
					"{\"memberId\":\"" + leader + "\",\"functionId\":\"" + leaderFunction + "\"}");
		}

		send(admin, post("/api/members/" + leader + "/invite-trainer"), "{}").andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2));

		// The invitation is accepted by setting the password.
		String link = deliverMails().getLast().body();
		var matcher = java.util.regex.Pattern.compile("/#/token/([A-Za-z0-9_-]+)").matcher(link);
		assertThat(matcher.find()).isTrue();
		String token = matcher.group(1);
		mvc.perform(post("/api/auth/tokens/" + token).contentType(MediaType.APPLICATION_JSON)
			.content("{\"password\":\"" + PASSWORD + "\"}")).andExpect(status().isOk());
		String trainer = login("lena@example.ch");
		mvc.perform(as(get("/api/groups"), trainer, club))
			.andExpect(jsonPath("$[*].name", Matchers.contains("Deciji Ansambl", "Pripremni Ansambl")));
		assertThat(superuser().sql("SELECT u.email FROM member m JOIN app_user u ON u.id = m.user_id")
			.query(String.class).single()).isEqualTo("lena@example.ch");
	}

	@Test
	void onlyLeadersAreInvited() throws Exception {
		String member = id(send(admin, post("/api/members"), "{\"lastName\":\"Muster\",\"email\":\"m@example.ch\"}"));
		send(admin, post("/api/members/" + member + "/invite-trainer"), "{}").andExpect(status().isBadRequest());
	}

	// ---------------------------------------------------------------- 5.4

	@Test
	void foreignGroupIs403() throws Exception {
		String own = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		String other = id(send(admin, post("/api/groups"), "{\"name\":\"U14\"}"));
		String trainer = trainerOf(own, "trainer@example.ch");
		String child = member("Muster", "Mia");

		mvc.perform(as(get("/api/groups/" + other), trainer, club)).andExpect(status().isForbidden());
		send(trainer, post("/api/groups/" + other + "/members"), "{\"memberId\":\"" + child + "\"}")
			.andExpect(status().isForbidden());
		mvc.perform(as(get("/api/groups/" + other + "/trainings").param("from", "2027-01-01").param("to", "2027-02-01"),
				trainer, club)).andExpect(status().isForbidden());
		mvc.perform(as(get("/api/groups"), trainer, club)).andExpect(jsonPath("$[*].name", Matchers.contains("U12")));
		// Another club's group is unknown.
		UUID otherClub = createClub("anderer");
		createUser("admin2@example.ch", otherClub, Role.ADMIN);
		String foreign = id(send(login("admin2@example.ch"), otherClub, post("/api/groups"), "{\"name\":\"X\"}"));
		mvc.perform(as(get("/api/groups/" + foreign), admin, club)).andExpect(status().isNotFound());
	}

	@Test
	void trainerSeesNoAddress() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		String trainer = trainerOf(group, "trainer@example.ch");
		mvc.perform(as(post("/api/custom-fields"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Schuhgrösse\",\"type\":\"NUMBER\"}"));
		String child = id(send(admin, post("/api/members"), """
				{"lastName":"Muster","firstName":"Mia","birthDate":"2016-03-01","street":"Geheimweg 1","postalCode":"4500",
				 "city":"Solothurn","iban":"CH9300762011623852957","customFields":{"Schuhgrösse":"34"},
				 "guardians":[{"relation":"Mutter","name":"Ana Muster","phone":"079 123 45 67"}]}"""));
		send(admin, post("/api/groups/" + group + "/members"), "{\"memberId\":\"" + child + "\"}");

		String body = mvc.perform(as(get("/api/groups/" + group), trainer, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.participants[0].birthYear").value(2016))
			.andExpect(jsonPath("$.participants[0].guardians[0].phone").value("079 123 45 67"))
			.andExpect(jsonPath("$.participants[0].customFields['Schuhgrösse']").value("34"))
			.andExpect(jsonPath("$.participants[0].address").doesNotExist())
			.andExpect(jsonPath("$.participants[0].street").doesNotExist())
			.andReturn().getResponse().getContentAsString();
		assertThat(body).doesNotContain("Geheimweg", "4500", "CH9300762011623852957", "2016-03-01");
		// The full member record stays closed.
		mvc.perform(as(get("/api/members/" + child), trainer, club)).andExpect(status().isForbidden());
	}

	// ---------------------------------------------------------------- helpers

	private String trainerOf(String group, String email) throws Exception {
		UUID user = createUser(email, club, Role.TRAINER);
		send(admin, post("/api/groups/" + group + "/trainers"), "{\"userId\":\"" + user + "\"}").andExpect(status().isOk());
		return login(email);
	}

	private String member(String last, String first) throws Exception {
		return id(send(admin, post("/api/members"), "{\"lastName\":\"" + last + "\",\"firstName\":\"" + first + "\"}"));
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return send(token, club, request, body);
	}

	private ResultActions send(String token, UUID clubId, MockHttpServletRequestBuilder request, String body)
			throws Exception {
		return mvc.perform(as(request, token, clubId).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	/** {@code id}, or {@code membershipId} for memberships. */
	private static String id(ResultActions result) throws Exception {
		java.util.Map<String, Object> body = JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$");
		return String.valueOf(body.containsKey("id") ? body.get("id") : body.get("membershipId"));
	}

}
