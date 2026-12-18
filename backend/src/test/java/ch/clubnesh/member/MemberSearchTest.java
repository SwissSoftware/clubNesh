package ch.clubnesh.member;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/** Task 4.3: search and one filter test per criterion. */
class MemberSearchTest extends IntegrationTest {

	UUID club;
	String admin;
	String mueller;
	String muelli;
	String beispiel;
	String firma;
	String passive;
	UUID group;
	UUID function;

	@BeforeEach
	void members() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
		mvc.perform(as(post("/api/custom-fields"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Schuhgrösse\",\"type\":\"NUMBER\"}"));
		mueller = create("{\"lastName\":\"Müller\",\"firstName\":\"Hans\",\"birthDate\":\"1980-03-01\",\"street\":\"Hauptstrasse 5\",\"postalCode\":\"4500\"}");
		muelli = create("{\"lastName\":\"Muster\",\"firstName\":\"Mülli\",\"birthDate\":\"2015-06-01\",\"customFields\":{\"Schuhgrösse\":\"38\"}}");
		beispiel = create("{\"lastName\":\"Beispiel\",\"firstName\":\"Eva\",\"birthDate\":\"2015-01-01\",\"street\":\"Hauptstr. 5\",\"postalCode\":\"4500\"}");
		firma = create("{\"company\":\"Müllerei AG\"}");
		passive = create("{\"lastName\":\"Passiv\",\"status\":\"PASSIVE\"}");
		create("{\"lastName\":\"Müller\",\"firstName\":\"Lena\",\"street\":\"Hauptstrasse 5\",\"postalCode\":\"4500\"}");
		group = superuser().sql("INSERT INTO training_group (club_id, name) VALUES (?, 'Deciji Ansambl') RETURNING id")
			.param(club).query(UUID.class).single();
		function = superuser().sql("INSERT INTO group_function (club_id, name, is_leader) VALUES (?, 'Leiter', true) RETURNING id")
			.param(club).query(UUID.class).single();
		superuser().sql("INSERT INTO group_membership (club_id, group_id, member_id, valid_from) VALUES (?, ?, ?, '2026-01-01')")
			.params(club, group, UUID.fromString(muelli)).update();
		superuser().sql("""
				INSERT INTO group_membership (club_id, group_id, member_id, function_id, valid_from)
				VALUES (?, ?, ?, ?, '2026-01-01')""").params(club, group, UUID.fromString(beispiel), function).update();
	}

	@Test
	void searchByName() throws Exception {
		// "mül" in first or last name, any case; the company "Müllerei AG" matches too.
		search("q", "MÜL").andExpect(jsonPath("$[*].displayName", Matchers.containsInAnyOrder(
				"Müller Hans", "Müller Lena", "Muster Mülli", "Müllerei AG")));
	}

	@Test
	void byCompany() throws Exception {
		search("q", "ei ag").andExpect(jsonPath("$[*].id", Matchers.contains(firma)));
	}

	@Test
	void byNumber() throws Exception {
		search("q", "2").andExpect(jsonPath("$[*].id", Matchers.contains(muelli)));
	}

	@Test
	void byStatus() throws Exception {
		search("status", "PASSIVE").andExpect(jsonPath("$[*].id", Matchers.contains(passive)));
	}

	@Test
	void byGroup() throws Exception {
		search("groupId", group.toString()).andExpect(jsonPath("$[*].id", Matchers.contains(beispiel, muelli)))
			.andExpect(jsonPath("$[0].groups").value("Deciji Ansambl (Leiter)"));
	}

	@Test
	void byFunction() throws Exception {
		search("functionId", function.toString()).andExpect(jsonPath("$[*].id", Matchers.contains(beispiel)));
	}

	@Test
	void byBirthYear() throws Exception {
		search("birthYear", "2015").andExpect(jsonPath("$[*].id", Matchers.contains(beispiel, muelli)));
	}

	@Test
	void byHousehold() throws Exception {
		String household = JsonPath.read(mvc.perform(as(get("/api/members/" + mueller), admin, club)).andReturn()
			.getResponse().getContentAsString(), "$.householdId");
		search("householdId", household).andExpect(jsonPath("$[*].displayName",
				Matchers.contains("Müller Hans", "Müller Lena")));
	}

	@Test
	void byCustomField() throws Exception {
		search("cf.Schuhgrösse", "38").andExpect(jsonPath("$[*].id", Matchers.contains(muelli)));
	}

	private ResultActions search(String param, String value) throws Exception {
		return mvc.perform(as(get("/api/members").param(param, value), admin, club));
	}

	private String create(String body) throws Exception {
		return JsonPath.read(mvc.perform(as(post("/api/members"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(body)).andReturn().getResponse().getContentAsString(), "$.id");
	}

}
