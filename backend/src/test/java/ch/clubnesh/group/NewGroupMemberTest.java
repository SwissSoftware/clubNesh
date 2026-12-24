package ch.clubnesh.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/** Change add-member-in-group: new members entered in a group by the admin or its trainers. */
class NewGroupMemberTest extends IntegrationTest {

	static final String MIA = "{\"firstName\":\"Mia\",\"lastName\":\"Muster\",\"birthDate\":\"2016-03-01\"}";

	UUID club;
	String admin;
	String group;
	String trainer;

	@BeforeEach
	void club() throws Exception {
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
		group = group("U12");
		trainer = trainerOf(group, "trainer@example.ch");
	}

	// ---------------------------------------------------------------- create

	@Test
	void trainerCreatesChild() throws Exception {
		String training = read(send(admin, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-01-12\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}"), "$.id");

		String child = read(create(trainer, group, MIA).andExpect(status().isCreated())
			.andExpect(jsonPath("$.number").isNumber())
			.andExpect(jsonPath("$.validFrom").value("2027-01-10")), "$.memberId");

		mvc.perform(as(get("/api/members/" + child), admin, club))
			.andExpect(jsonPath("$.number").isNumber())
			.andExpect(jsonPath("$.status").value("ACTIVE"))
			.andExpect(jsonPath("$.entryDate").value("2027-01-10"))
			.andExpect(jsonPath("$.shipping").value("EMAIL"));
		mvc.perform(as(get("/api/groups/" + group), trainer, club))
			.andExpect(jsonPath("$.participants[*].memberId", Matchers.contains(child)));
		String attendance = mvc.perform(as(get("/api/trainings/" + training + "/attendance"), trainer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(attendance).contains(child);
	}

	@Test
	void adminCreatesLeaderFromADate() throws Exception {
		String leader = read(send(admin, post("/api/functions"), "{\"name\":\"Leiter\",\"leader\":true}"), "$.id");

		String member = read(create(admin, group, "{\"firstName\":\"Lena\",\"lastName\":\"Leiter\",\"functionId\":\"" + leader
				+ "\",\"validFrom\":\"2027-01-05\"}").andExpect(status().isCreated()), "$.memberId");

		mvc.perform(as(get("/api/groups/" + group), admin, club))
			.andExpect(jsonPath("$.leaders[*].memberId", Matchers.contains(member)))
			.andExpect(jsonPath("$.leaders[0].validFrom").value("2027-01-05"))
			.andExpect(jsonPath("$.participants.length()").value(0));
		mvc.perform(as(get("/api/members/" + member), admin, club))
			.andExpect(jsonPath("$.entryDate").value("2027-01-05"));
	}

	@Test
	void invalidInputSavesNothing() throws Exception {
		create(trainer, group, "{\"firstName\":\"Mia\",\"lastName\":\"Muster\",\"functionId\":\"" + UUID.randomUUID() + "\"}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.functionId").exists());
		create(trainer, group, "{\"firstName\":\"Mia\",\"lastName\":\"Muster\",\"customFields\":{\"Unbekannt\":\"1\"}}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors['customFields.Unbekannt']").exists());
		assertNothingSaved();
	}

	@Test
	void namesAreRequired() throws Exception {
		create(trainer, group, "{\"firstName\":\"Mia\",\"lastName\":\" \"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.lastName").value("Bitte einen Nachnamen angeben."))
			.andExpect(jsonPath("$.errors.firstName").doesNotExist());
		create(trainer, group, "{\"lastName\":\"Muster\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.firstName").value("Bitte einen Vornamen angeben."));
		assertNothingSaved();
	}

	@Test
	void motherIsEmergencyContact() throws Exception {
		create(trainer, group, """
				{"firstName":"Mia","lastName":"Muster",
				 "guardians":[{"relation":"Mutter","name":"Ana Muster","phone":"079 123 45 67"}]}""")
			.andExpect(status().isCreated());
		mvc.perform(as(get("/api/groups/" + group), trainer, club))
			.andExpect(jsonPath("$.participants[0].guardians[0].relation").value("Mutter"))
			.andExpect(jsonPath("$.participants[0].guardians[0].name").value("Ana Muster"))
			.andExpect(jsonPath("$.participants[0].guardians[0].phone").value("079 123 45 67"));
	}

	// ---------------------------------------------------------------- access and privacy

	@Test
	void foreignGroupIsForbidden() throws Exception {
		create(trainer, group("U14"), MIA).andExpect(status().isForbidden());
		assertNothingSaved();
	}

	@Test
	void treasurerIsForbidden() throws Exception {
		createUser("kassier@example.ch", club, Role.TREASURER);
		create(login("kassier@example.ch"), group, MIA).andExpect(status().isForbidden());
		assertNothingSaved();
	}

	@Test
	void archivedGroupIsRejected() throws Exception {
		send(admin, post("/api/groups/" + group + "/archive"), "").andExpect(status().isOk());
		create(admin, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Die Gruppe ist archiviert."))
			.andExpect(jsonPath("$.duplicate").doesNotExist());
		assertNothingSaved();
	}

	@Test
	void trainerCannotCreateMembersOutsideAGroup() throws Exception {
		send(trainer, post("/api/members"), MIA).andExpect(status().isForbidden());
		assertNothingSaved();
	}

	@Test
	void guardianIsNeverLinked() throws Exception {
		String other = member("""
				{"firstName":"Olga","lastName":"Fremd","email":"olga@example.ch","phoneMobile":"079 999 99 99"}""");

		String body = create(trainer, group, """
				{"firstName":"Mia","lastName":"Muster",
				 "guardians":[{"relation":"Mutter","name":"Ana Muster","linkedMemberId":"%s"}]}""".formatted(other))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.guardians[0].name").value("Ana Muster"))
			.andReturn().getResponse().getContentAsString();

		assertThat(body).doesNotContain("Olga", "olga@example.ch", "079 999 99 99");
		assertThat(count("guardian WHERE linked_member_id IS NOT NULL")).isZero();
	}

	@Test
	void addressIsHiddenFromTheTrainer() throws Exception {
		String response = create(trainer, group, """
				{"firstName":"Mia","lastName":"Muster","street":"Geheimweg 1","addressExtra":"Hinterhaus",
				 "postalCode":"4500","city":"Solothurn"}""")
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String view = mvc.perform(as(get("/api/groups/" + group), trainer, club)).andReturn().getResponse()
			.getContentAsString();

		assertThat(response).doesNotContain("Geheimweg", "Hinterhaus", "Solothurn");
		assertThat(view).contains("Mia").doesNotContain("Geheimweg", "Hinterhaus", "Solothurn");
		String child = JsonPath.read(response, "$.memberId");
		mvc.perform(as(get("/api/members/" + child), admin, club))
			.andExpect(jsonPath("$.street").value("Geheimweg 1"))
			.andExpect(jsonPath("$.addressExtra").value("Hinterhaus"))
			.andExpect(jsonPath("$.postalCode").value("4500"))
			.andExpect(jsonPath("$.city").value("Solothurn"));
	}

	// ---------------------------------------------------------------- audit

	@Test
	void creationIsAudited() throws Exception {
		int number = JsonPath.read(create(trainer, group, MIA).andReturn().getResponse().getContentAsString(), "$.number");

		String log = mvc.perform(as(get("/api/audit").param("action", "MEMBER_CREATED_IN_GROUP"), admin, club))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].userEmail").value("trainer@example.ch"))
			.andExpect(jsonPath("$[0].target").value("Mitglied " + number))
			.andExpect(jsonPath("$[0].details", Matchers.containsString("U12")))
			.andReturn().getResponse().getContentAsString();
		assertThat(log).doesNotContain("Mia", "Muster");
	}

	// ---------------------------------------------------------------- duplicates

	@Test
	void sameNameAndBirthDateWarns() throws Exception {
		String existing = member("{\"firstName\":\"Zoë\",\"lastName\":\"Müller\",\"birthDate\":\"2016-03-01\"}");

		create(trainer, group, "{\"firstName\":\" zoË \",\"lastName\":\"mÜLLER\",\"birthDate\":\"2016-03-01\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("ASSIGNABLE"))
			.andExpect(jsonPath("$.duplicate.memberId").value(existing))
			.andExpect(jsonPath("$.duplicate.displayName").value("Müller Zoë"))
			.andExpect(jsonPath("$.duplicate.number").isNumber());
		assertSaved(1, 0);
	}

	@Test
	void createdAnyway() throws Exception {
		member(MIA);
		create(trainer, group, MIA).andExpect(status().isConflict());
		assertSaved(1, 0);
		create(trainer, group, MIA.replace("}", ",\"allowDuplicate\":true}")).andExpect(status().isCreated());
		assertSaved(2, 1);
	}

	@Test
	void otherBirthDateDoesNotWarn() throws Exception {
		member(MIA.replace("2016", "2012"));
		create(trainer, group, MIA).andExpect(status().isCreated());
		assertSaved(2, 1);
	}

	@Test
	void existingMemberOfAnotherGroupIsAdded() throws Exception {
		String existing = read(create(admin, group("U14"), MIA), "$.memberId");

		String offered = read(create(trainer, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("ASSIGNABLE")), "$.duplicate.memberId");
		assertThat(offered).isEqualTo(existing);
		assertSaved(1, 1);
		send(trainer, post("/api/groups/" + group + "/members"),
				"{\"memberId\":\"" + offered + "\",\"validFrom\":\"2027-01-11\"}").andExpect(status().isCreated())
			.andExpect(jsonPath("$.validFrom").value("2027-01-11"));
		assertSaved(1, 2);
	}

	@Test
	void onlyTheNameMatches() throws Exception {
		String existing = member(MIA);
		String withoutDate = "{\"firstName\":\"Mia\",\"lastName\":\"Muster\"}";

		String body = create(trainer, group, withoutDate).andExpect(status().isConflict())
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<java.util.Map<String, Object>>read(body, "$.duplicate"))
			.containsOnly(java.util.Map.entry("state", "NAME_ONLY"));
		assertThat(body).doesNotContain(existing, "2016-03-01");
		// The admin may see members anyway.
		create(admin, group, withoutDate).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("ASSIGNABLE"))
			.andExpect(jsonPath("$.duplicate.memberId").value(existing));
		assertSaved(1, 0);
	}

	@Test
	void nameOnlyHidesGroupAndStatus() throws Exception {
		// Without birth date on the existing side: neither "in the group" nor "left" is revealed to the trainer.
		create(admin, group, "{\"firstName\":\"Mia\",\"lastName\":\"Muster\"}").andExpect(status().isCreated());
		member("{\"firstName\":\"Tim\",\"lastName\":\"Tanz\",\"status\":\"LEFT\",\"exitDate\":\"2026-06-30\"}");

		create(trainer, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("NAME_ONLY"));
		create(trainer, group, "{\"firstName\":\"Tim\",\"lastName\":\"Tanz\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("NAME_ONLY"));
		assertSaved(2, 1);
	}

	@Test
	void alreadyInTheGroup() throws Exception {
		create(trainer, group, MIA).andExpect(status().isCreated());
		create(trainer, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("IN_GROUP"))
			.andExpect(jsonPath("$.duplicate.displayName").value("Muster Mia"))
			.andExpect(jsonPath("$.duplicate.memberId").doesNotExist());
		assertSaved(1, 1);
	}

	@Test
	void formerMember() throws Exception {
		member(MIA.replace("}", ",\"status\":\"LEFT\",\"exitDate\":\"2026-06-30\"}"));
		create(trainer, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.state").value("LEFT"))
			.andExpect(jsonPath("$.duplicate.memberId").doesNotExist());
		assertSaved(1, 0);
	}

	@Test
	void sameBirthDateWinsOverMissingOne() throws Exception {
		member("{\"firstName\":\"Mia\",\"lastName\":\"Muster\"}");
		String same = member(MIA);
		create(trainer, group, MIA).andExpect(status().isConflict())
			.andExpect(jsonPath("$.duplicate.memberId").value(same));
	}

	// ---------------------------------------------------------------- helpers

	private void assertNothingSaved() {
		assertSaved(0, 0);
	}

	private void assertSaved(long members, long memberships) {
		assertThat(count("member")).isEqualTo(members);
		assertThat(count("group_membership")).isEqualTo(memberships);
	}

	private long count(String from) {
		return superuser().sql("SELECT count(*) FROM " + from).query(Long.class).single();
	}

	private ResultActions create(String token, String groupId, String body) throws Exception {
		return send(token, post("/api/groups/" + groupId + "/new-member"), body);
	}

	private String group(String name) throws Exception {
		return read(send(admin, post("/api/groups"), "{\"name\":\"" + name + "\"}"), "$.id");
	}

	private String member(String body) throws Exception {
		return read(send(admin, post("/api/members"), body).andExpect(status().isCreated()), "$.id");
	}

	private String trainerOf(String groupId, String email) throws Exception {
		UUID user = createUser(email, club, Role.TRAINER);
		send(admin, post("/api/groups/" + groupId + "/trainers"), "{\"userId\":\"" + user + "\"}").andExpect(status().isOk());
		return login(email);
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String read(ResultActions result, String path) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
	}

}
