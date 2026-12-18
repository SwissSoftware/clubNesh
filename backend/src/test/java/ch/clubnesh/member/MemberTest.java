package ch.clubnesh.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/** Task 4.2: member API with validation, status and exit, guardians and custom fields. */
class MemberTest extends IntegrationTest {

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void neitherNameNorCompany() throws Exception {
		save(post("/api/members"), "{\"firstName\":\"Ana\"}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.lastName").value("Bitte Nachname oder Firma angeben."))
			.andExpect(jsonPath("$.errors.company").value("Bitte Nachname oder Firma angeben."));
		assertThat(superuser().sql("SELECT count(*) FROM member").query(Long.class).single()).isZero();
	}

	@Test
	void sponsorAsCompany() throws Exception {
		save(post("/api/members"), "{\"company\":\"Gasthof Muster\",\"street\":\"Dorfstrasse 1\",\"postalCode\":\"4500\",\"city\":\"Solothurn\"}")
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.displayName").value("Gasthof Muster"));
		mvc.perform(as(get("/api/members"), admin, club)).andExpect(jsonPath("$[0].displayName").value("Gasthof Muster"));
	}

	@Test
	void consecutiveMemberNumbers() throws Exception {
		for (int i = 1; i <= 3; i++) {
			save(post("/api/members"), "{\"lastName\":\"Muster" + i + "\"}").andExpect(jsonPath("$.number").value(i));
		}
		// Each club counts on its own.
		UUID other = createClub("anderer");
		createUser("admin2@example.ch", other, Role.ADMIN);
		mvc.perform(as(post("/api/members"), login("admin2@example.ch"), other).contentType(MediaType.APPLICATION_JSON)
			.content("{\"lastName\":\"Fremd\"}")).andExpect(jsonPath("$.number").value(1));
	}

	@Test
	void motherIsAMemberHerself() throws Exception {
		String mother = id(save(post("/api/members"),
				"{\"lastName\":\"Muster\",\"firstName\":\"Ana\",\"phoneMobile\":\"079 111 11 11\",\"email\":\"ana@example.ch\"}"));
		String child = id(save(post("/api/members"), """
				{"lastName":"Muster","firstName":"Mia","birthDate":"2016-05-01",
				 "guardians":[{"relation":"Mutter","linkedMemberId":"%s"}]}""".formatted(mother)));

		mvc.perform(as(get("/api/members/" + child), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.guardians[0].relation").value("Mutter"))
			.andExpect(jsonPath("$.guardians[0].name").value("Ana Muster"))
			.andExpect(jsonPath("$.guardians[0].phone").value("079 111 11 11"));

		// Not stored twice: a new number of the mother shows at the child right away.
		save(put("/api/members/" + mother),
				"{\"lastName\":\"Muster\",\"firstName\":\"Ana\",\"phoneMobile\":\"079 222 22 22\"}").andExpect(status().isOk());
		mvc.perform(as(get("/api/members/" + child), admin, club))
			.andExpect(jsonPath("$.guardians[0].phone").value("079 222 22 22"));
		assertThat(superuser().sql("SELECT phone FROM guardian").query(String.class).optional()).isEmpty();
	}

	@Test
	void recordExit() throws Exception {
		String id = id(save(post("/api/members"), "{\"lastName\":\"Muster\",\"firstName\":\"Ana\"}"));
		UUID group = superuser().sql("INSERT INTO training_group (club_id, name) VALUES (?, 'Deciji Ansambl') RETURNING id")
			.param(club).query(UUID.class).single();
		superuser().sql("INSERT INTO group_membership (club_id, group_id, member_id, valid_from) VALUES (?, ?, ?, '2025-08-01')")
			.params(club, group, UUID.fromString(id)).update();

		save(put("/api/members/" + id), "{\"lastName\":\"Muster\",\"firstName\":\"Ana\",\"status\":\"LEFT\"}")
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.exitDate").exists());
		save(put("/api/members/" + id),
				"{\"lastName\":\"Muster\",\"firstName\":\"Ana\",\"status\":\"LEFT\",\"exitDate\":\"2026-12-31\"}")
			.andExpect(status().isOk());

		// In the group up to 31.12., from 1.1. in none.
		assertThat(superuser().sql("SELECT valid_to::text FROM group_membership").query(String.class).single())
			.isEqualTo("2026-12-31");
		// Not in the standard list; shown with the status filter.
		mvc.perform(as(get("/api/members"), admin, club)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(as(get("/api/members").param("status", "LEFT"), admin, club))
			.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void shoeSizeForCostumes() throws Exception {
		mvc.perform(as(post("/api/custom-fields"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Schuhgrösse\",\"type\":\"NUMBER\"}")).andExpect(status().isCreated());
		String id = id(save(post("/api/members"), "{\"lastName\":\"Muster\",\"customFields\":{\"Schuhgrösse\":\"38\"}}"));

		mvc.perform(as(get("/api/members/" + id), admin, club))
			.andExpect(jsonPath("$.customFields['Schuhgrösse']").value("38"));
		save(put("/api/members/" + id), "{\"lastName\":\"Muster\",\"customFields\":{\"Schuhgrösse\":\"gross\"}}")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors['customFields.Schuhgrösse']").value("Bitte eine Zahl eingeben."));
	}

	@Test
	void treasurerReadsTrainerDoesNot() throws Exception {
		String id = id(save(post("/api/members"), "{\"lastName\":\"Muster\"}"));
		createUser("kassier@example.ch", club, Role.TREASURER);
		createUser("trainer@example.ch", club, Role.TRAINER);
		String treasurer = login("kassier@example.ch");
		mvc.perform(as(get("/api/members/" + id), treasurer, club)).andExpect(status().isOk());
		mvc.perform(as(put("/api/members/" + id), treasurer, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"lastName\":\"X\"}")).andExpect(status().isForbidden());
		mvc.perform(as(get("/api/members"), login("trainer@example.ch"), club)).andExpect(status().isForbidden());
	}

	private ResultActions save(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			String body) throws Exception {
		return mvc.perform(as(request, admin, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
