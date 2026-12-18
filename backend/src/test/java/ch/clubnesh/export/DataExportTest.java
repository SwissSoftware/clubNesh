package ch.clubnesh.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.ExportFiles;
import ch.clubnesh.support.IntegrationTest;
import ch.clubnesh.support.TestImages;

/** Task 2.9: export as background job, ZIP with only the own club's data, download link valid 24 hours. */
class DataExportTest extends IntegrationTest {

	UUID a;
	UUID b;
	String adminA;

	@BeforeEach
	void twoClubsWithData() throws Exception {
		a = createClub("verein-a");
		b = createClub("verein-b");
		createUser("admin-a@example.ch", a, Role.ADMIN);
		createUser("admin-b@example.ch", b, Role.ADMIN);
		adminA = login("admin-a@example.ch");
		String adminB = login("admin-b@example.ch");
		account(adminA, a, "CH4431999123000889012");
		account(adminB, b, "CH9300762011623852957");
		mvc.perform(as(multipart(HttpMethod.PUT, "/api/club/logo")
			.file(new MockMultipartFile("file", "logo.png", "image/png", TestImages.png())), adminA, a));
	}

	@Test
	void zipContainsOnlyTheOwnClub() throws Exception {
		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("club.csv", "club_counter.csv", "payment_account.csv", "audit_event.csv",
				"user_club_role.csv", "mail_outbox.csv", "users.csv", "logo.png");
		assertThat(files.get("club.csv")).contains("verein-a").doesNotContain("verein-b");
		assertThat(files.get("payment_account.csv")).contains("CH4431999123000889012")
			.doesNotContain("CH9300762011623852957");
		assertThat(files.get("users.csv")).contains("admin-a@example.ch");
		String everything = String.join("\n", files.values());
		assertThat(everything).doesNotContain(b.toString(), "admin-b@example.ch", "CH9300762011623852957", "verein-b");
		// Machine-readable: UTF-8 with BOM, header row.
		assertThat(files.get("club.csv")).startsWith("\uFEFFid,code,name");
	}

	/** Task 4.10: members, guardians, custom fields and households are part of the export. */
	@Test
	void memberDataIsExported() throws Exception {
		mvc.perform(as(post("/api/custom-fields"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Schuhgrösse\",\"type\":\"NUMBER\"}"));
		for (String first : new String[] { "Ana", "Mia" }) {
			mvc.perform(as(post("/api/members"), adminA, a).contentType(MediaType.APPLICATION_JSON).content("""
					{"lastName":"Exportmuster","firstName":"%s","street":"Hauptstrasse 5","postalCode":"4500",
					 "guardians":[{"relation":"Grossmutter","name":"Oma Exportmuster"}],"customFields":{"Schuhgrösse":"37"}}"""
				.formatted(first))).andExpect(status().isCreated());
		}
		String adminB = login("admin-b@example.ch");
		mvc.perform(as(post("/api/members"), adminB, b).contentType(MediaType.APPLICATION_JSON)
			.content("{\"lastName\":\"Fremdverein\"}")).andExpect(status().isCreated());

		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("member.csv", "guardian.csv", "custom_field.csv", "custom_field_value.csv",
				"household.csv", "household_member.csv");
		assertThat(files.get("member.csv")).contains("Exportmuster").doesNotContain("Fremdverein");
		assertThat(files.get("guardian.csv")).contains("Oma Exportmuster");
		assertThat(files.get("custom_field.csv")).contains("Schuhgrösse");
		assertThat(files.get("custom_field_value.csv")).contains("37");
		assertThat(files.get("household_member.csv").lines().count()).isEqualTo(3);
	}

	/** Task 5.8: groups, functions, memberships, series and trainings are part of the export. */
	@Test
	void groupDataIsExported() throws Exception {
		String group = com.jayway.jsonpath.JsonPath.read(mvc.perform(as(post("/api/groups"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Exportgruppe\"}")).andReturn().getResponse()
			.getContentAsString(), "$.id");
		String function = com.jayway.jsonpath.JsonPath.read(mvc.perform(as(post("/api/functions"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Exportleiter\",\"leader\":true}"))
			.andReturn().getResponse().getContentAsString(), "$.id");
		String member = com.jayway.jsonpath.JsonPath.read(mvc.perform(as(post("/api/members"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lastName\":\"Muster\"}")).andReturn().getResponse()
			.getContentAsString(), "$.id");
		mvc.perform(as(post("/api/groups/" + group + "/members"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content("{\"memberId\":\"" + member + "\",\"functionId\":\"" + function + "\"}"))
			.andExpect(status().isCreated());
		mvc.perform(as(post("/api/groups/" + group + "/series"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content("{\"weekday\":2,\"startTime\":\"18:00\",\"endTime\":\"19:30\",\"validFrom\":\"2027-01-11\",\"validTo\":\"2027-01-31\"}"))
			.andExpect(status().isCreated());

		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("training_group.csv", "group_function.csv", "group_membership.csv",
				"training_series.csv", "training.csv", "group_trainer.csv", "club_closure.csv");
		assertThat(files.get("training_group.csv")).contains("Exportgruppe");
		assertThat(files.get("group_function.csv")).contains("Exportleiter");
		assertThat(files.get("group_membership.csv")).contains(member);
		assertThat(files.get("training.csv").lines().count()).isEqualTo(4);
	}

	@Test
	void downloadLinkIsMailedAndValid24Hours() throws Exception {
		String body = mvc.perform(as(post("/api/exports"), adminA, a)).andExpect(status().isAccepted())
			.andExpect(jsonPath("$.status").value("DONE"))
			.andReturn().getResponse().getContentAsString();
		String url = JsonPath.read(body, "$.downloadUrl");
		String path = url.substring(url.indexOf("/api/"));

		var mail = deliverMails().stream().filter(m -> m.subject().contains("Datenexport")).findFirst().orElseThrow();
		assertThat(mail.to()).isEqualTo("admin-a@example.ch");
		assertThat(mail.body()).contains(url);

		mvc.perform(get(path)).andExpect(status().isOk());
		clock.advance(Duration.ofHours(24).plusMinutes(1));
		mvc.perform(get(path)).andExpect(status().isNotFound());
		mvc.perform(get("/api/exports/download/erfunden")).andExpect(status().isNotFound());
	}

	@Test
	void onlyTheAdminExports() throws Exception {
		createUser("kassier@example.ch", a, Role.TREASURER);
		mvc.perform(as(post("/api/exports"), login("kassier@example.ch"), a)).andExpect(status().isForbidden());
	}

	/** Requests an export and returns the files of the ZIP. */
	Map<String, String> export(String token, UUID club) throws Exception {
		String body = mvc.perform(as(post("/api/exports"), token, club)).andExpect(status().isAccepted())
			.andReturn().getResponse().getContentAsString();
		String url = JsonPath.read(body, "$.downloadUrl");
		byte[] zip = mvc.perform(get(url.substring(url.indexOf("/api/")))).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();
		return ExportFiles.read(zip);
	}

	private void account(String token, UUID club, String iban) throws Exception {
		mvc.perform(as(post("/api/club/accounts"), token, club).contentType(MediaType.APPLICATION_JSON)
			.content(json("label", "Konto", "iban", iban, "holderName", "Verein", "holderPostalCode", "4500",
					"holderCity", "Solothurn")))
			.andExpect(status().isCreated());
		mvc.perform(as(put("/api/club/settings"), token, club).contentType(MediaType.APPLICATION_JSON)
			.content(json("name", "Verein " + club, "city", "Solothurn")))
			.andExpect(status().isOk());
	}

}
