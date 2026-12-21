package ch.clubnesh.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.member.HouseholdService.HouseholdMember;
import ch.clubnesh.support.IntegrationTest;

/** Task 4.4: household detection and manual decisions. */
class HouseholdTest extends IntegrationTest {

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void familyWithSameLastName() throws Exception {
		String father = create("Muster", "Hans", "1980-01-01", "Hauptstr. 5", null);
		String mother = create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", "ana@example.ch");
		String child = create("Muster", "Mia", "2016-01-01", "Hauptstrasse  5", null);
		create("Muster", "Fremd", "1970-01-01", "Hauptstrasse 7", null);

		overview().andExpect(jsonPath("$.households.length()").value(1))
			.andExpect(jsonPath("$.households[0].members[*].id", Matchers.containsInAnyOrder(father, mother, child)))
			// Oldest adult with e-mail.
			.andExpect(jsonPath("$.households[0].recipientId").value(mother))
			.andExpect(jsonPath("$.suggestions.length()").value(0));
	}

	@Test
	void sameAddressOtherLastName() throws Exception {
		String a = create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", null);
		String b = create("Beispiel", "Ben", "2016-01-01", "Hauptstrasse 5", null);

		String suggestion = JsonPath.read(overview().andExpect(jsonPath("$.households.length()").value(0))
			.andExpect(jsonPath("$.suggestions.length()").value(1))
			.andReturn().getResponse().getContentAsString(), "$.suggestions[0].id");

		mvc.perform(as(post("/api/households/suggestions/" + suggestion + "/confirm"), admin, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.households[0].members[*].id", Matchers.containsInAnyOrder(a, b)))
			.andExpect(jsonPath("$.suggestions.length()").value(0));
	}

	@Test
	void rejectedSuggestionDoesNotComeBack() throws Exception {
		create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", null);
		create("Beispiel", "Ben", "2016-01-01", "Hauptstrasse 5", null);
		String suggestion = JsonPath.read(overview().andReturn().getResponse().getContentAsString(), "$.suggestions[0].id");
		mvc.perform(as(post("/api/households/suggestions/" + suggestion + "/reject"), admin, club)).andExpect(status().isOk());
		mvc.perform(as(post("/api/households/detect"), admin, club)).andExpect(jsonPath("$.suggestions.length()").value(0));
	}

	@Test
	void moving() throws Exception {
		create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", null);
		create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", null);
		String child = create("Muster", "Mia", "2005-01-01", "Hauptstrasse 5", null);

		mvc.perform(as(put("/api/members/" + child), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(member("Muster", "Mia", "2005-01-01", "Bahnhofstrasse 1", null))).andExpect(status().isOk());

		overview().andExpect(jsonPath("$.households[0].members.length()").value(2))
			.andExpect(jsonPath("$.households[0].members[*].id", Matchers.not(Matchers.hasItem(child))))
			.andExpect(jsonPath("$.notices[0].memberId").value(child))
			.andExpect(jsonPath("$.notices[0].kind").value("MOVED_OUT"));
	}

	@Test
	void manualSeparationStays() throws Exception {
		create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", null);
		String uncle = create("Muster", "Paul", "1975-01-01", "Hauptstrasse 5", null);
		String household = JsonPath.read(overview().andReturn().getResponse().getContentAsString(), "$.households[0].id");

		mvc.perform(as(delete("/api/households/" + household + "/members/" + uncle), admin, club))
			.andExpect(status().isOk()).andExpect(jsonPath("$.households.length()").value(0));

		// Later detection (as after an import, and after an unrelated edit) does not merge them again.
		mvc.perform(as(post("/api/households/detect"), admin, club))
			.andExpect(jsonPath("$.households.length()").value(0))
			.andExpect(jsonPath("$.suggestions.length()").value(0));
		create("Muster", "Mia", "2016-01-01", "Hauptstrasse 5", null);
		overview().andExpect(jsonPath("$.households.length()").value(1))
			.andExpect(jsonPath("$.households[0].members[*].id", Matchers.not(Matchers.hasItem(uncle))));
	}

	@Test
	void chosenRecipient() throws Exception {
		create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", "hans@example.ch");
		String child = create("Muster", "Mia", "2016-01-01", "Hauptstrasse 5", null);
		String household = JsonPath.read(overview().andReturn().getResponse().getContentAsString(), "$.households[0].id");
		mvc.perform(as(put("/api/households/" + household + "/recipient"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"memberId\":\"" + child + "\"}"))
			.andExpect(jsonPath("$.households[0].recipientId").value(child))
			.andExpect(jsonPath("$.households[0].recipientChosen").value(true));
	}

	// ---------------------------------------------------------------- recipient without e-mail

	@Test
	void chosenRecipientWithoutEmailSuggestsTheOther() throws Exception {
		String father = create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", null);
		String mother = create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", "ana@example.ch");
		String household = JsonPath.read(overview().andReturn().getResponse().getContentAsString(), "$.households[0].id");

		setRecipient(household, father).andExpect(jsonPath("$.households[0].recipientId").value(father))
			.andExpect(jsonPath("$.households[0].recipientHasEmail").value(false))
			.andExpect(jsonPath("$.households[0].suggestedRecipientId").value(mother));

		// The quick action is the existing recipient endpoint.
		setRecipient(household, mother).andExpect(jsonPath("$.households[0].recipientId").value(mother))
			.andExpect(jsonPath("$.households[0].recipientHasEmail").value(true))
			.andExpect(jsonPath("$.households[0].suggestedRecipientId").value(Matchers.nullValue()));
	}

	@Test
	void householdWithoutAnyEmail() throws Exception {
		create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", null);
		create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", null);
		create("Muster", "Mia", "2016-01-01", "Hauptstrasse 5", null);

		overview().andExpect(jsonPath("$.households[0].recipientHasEmail").value(false))
			.andExpect(jsonPath("$.households[0].suggestedRecipientId").value(Matchers.nullValue()));
	}

	@Test
	void severalEmailsWithoutChoice() throws Exception {
		String father = create("Muster", "Hans", "1980-01-01", "Hauptstrasse 5", "hans@example.ch");
		create("Muster", "Ana", "1982-01-01", "Hauptstrasse 5", "ana@example.ch");

		overview().andExpect(jsonPath("$.households[0].recipientId").value(father))
			.andExpect(jsonPath("$.households[0].recipientChosen").value(false))
			.andExpect(jsonPath("$.households[0].recipientHasEmail").value(true))
			.andExpect(jsonPath("$.households[0].suggestedRecipientId").value(Matchers.nullValue()));
	}

	private org.springframework.test.web.servlet.ResultActions setRecipient(String household, String member)
			throws Exception {
		return mvc.perform(as(put("/api/households/" + household + "/recipient"), admin, club)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"memberId\":\"" + member + "\"}")).andExpect(status().isOk());
	}

	@Test
	void recipientRule() {
		var at = LocalDate.of(2027, 1, 1);
		var child = new HouseholdMember(UUID.randomUUID(), "Kind", LocalDate.of(2015, 1, 1), "kind@example.ch", false);
		var old = new HouseholdMember(UUID.randomUUID(), "Alt", LocalDate.of(1950, 1, 1), null, false);
		var parent = new HouseholdMember(UUID.randomUUID(), "Eltern", LocalDate.of(1980, 1, 1), "e@example.ch", false);
		assertThat(HouseholdService.defaultRecipient(List.of(child, old, parent), at)).isEqualTo(parent.id());
		assertThat(HouseholdService.defaultRecipient(List.of(child, old), at)).isEqualTo(old.id());
		assertThat(HouseholdService.defaultRecipient(List.of(child), at)).isEqualTo(child.id());
	}

	@Test
	void addressNormalization() {
		assertThat(HouseholdService.addressKey("Hauptstr. 5", "4500"))
			.isEqualTo(HouseholdService.addressKey("hauptstrasse 5", " 4500"))
			.isEqualTo(HouseholdService.addressKey("Hauptstr 5", "4500"));
		assertThat(HouseholdService.addressKey("Zürichstrasse 1", "8000"))
			.isEqualTo(HouseholdService.addressKey("Zuerichstr. 1", "8000"));
		assertThat(HouseholdService.addressKey("Hauptstrasse 5", "4500"))
			.isNotEqualTo(HouseholdService.addressKey("Hauptstrasse 5", "4501"));
		assertThat(HouseholdService.addressKey(null, "4500")).isNull();
	}

	private org.springframework.test.web.servlet.ResultActions overview() throws Exception {
		return mvc.perform(as(get("/api/households"), admin, club)).andExpect(status().isOk());
	}

	private String create(String last, String first, String birth, String street, String email) throws Exception {
		return JsonPath.read(mvc.perform(as(post("/api/members"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(member(last, first, birth, street, email))).andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString(), "$.id");
	}

	private static String member(String last, String first, String birth, String street, String email) {
		return """
				{"lastName":"%s","firstName":"%s","birthDate":"%s","street":"%s","postalCode":"4500","city":"Solothurn"%s}"""
			.formatted(last, first, birth, street, email == null ? "" : ",\"email\":\"" + email + "\"");
	}

}
