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

	/** Task 6.8: attendance, guests and history are part of the export. */
	@Test
	void attendanceIsExported() throws Exception {
		String group = JsonPath.read(mvc.perform(as(post("/api/groups"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Anwesenheitsgruppe\"}")).andReturn()
			.getResponse().getContentAsString(), "$.id");
		String member = JsonPath.read(mvc.perform(as(post("/api/members"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("{\"lastName\":\"Anwesend\"}")).andReturn().getResponse()
			.getContentAsString(), "$.id");
		mvc.perform(as(post("/api/groups/" + group + "/members"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content("{\"memberId\":\"" + member + "\"}")).andExpect(status().isCreated());
		String training = JsonPath.read(mvc.perform(as(post("/api/groups/" + group + "/trainings"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"date\":\"2027-01-10\",\"startTime\":\"18:00\",\"endTime\":\"19:00\"}")).andReturn()
			.getResponse().getContentAsString(), "$.id");
		mvc.perform(as(put("/api/trainings/" + training + "/attendance/" + member), adminA, a)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json("status", "PRESENT", "recordedAt", clock.instant().toString()))).andExpect(status().isOk());
		mvc.perform(as(post("/api/trainings/" + training + "/guests"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content(json("name", "Gast Schnupper"))).andExpect(status().isCreated());

		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("attendance.csv", "attendance_history.csv", "training_guest.csv",
				"training_trainer.csv");
		assertThat(files.get("attendance.csv")).contains(member, "PRESENT");
		assertThat(files.get("attendance_history.csv")).contains("admin-a@example.ch");
		assertThat(files.get("training_guest.csv")).contains("Gast Schnupper");
	}

	/** Change add-event-staffing, task 5.2: events, shifts and signups not yet purged are part of the export. */
	@Test
	void eventsAreExported() throws Exception {
		String event = JsonPath.read(mvc.perform(as(post("/api/events"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("""
					{"title":"Exportfest","startsAt":"2027-06-19T12:00:00Z","endsAt":"2027-06-19T22:00:00Z"}"""))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		String shift = JsonPath.read(mvc.perform(as(post("/api/events/" + event + "/shifts"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("""
					{"task":"Exportbar","startsAt":"2027-06-19T16:00:00Z","endsAt":"2027-06-19T19:00:00Z","needed":3}"""))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(as(post("/api/events/" + event + "/shifts/" + shift + "/signups"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json("firstName", "Hanna", "lastName", "Helferin", "email", "hanna@example.ch")))
			.andExpect(status().isCreated());

		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("events.csv", "event_shifts.csv", "event_signups.csv", "event.csv",
				"event_shift.csv", "event_signup.csv", "event_signup_person.csv");
		assertThat(files).doesNotContainKey("public_event_link.csv");
		assertThat(files.get("events.csv")).startsWith("\uFEFFid,title,").contains("Exportfest", ",1,3");
		assertThat(files.get("event_shifts.csv")).contains("Exportbar", "Exportfest");
		assertThat(files.get("event_signups.csv")).contains("Hanna", "Helferin", "hanna@example.ch", "Exportbar");
		assertThat(files.get("event_signup_person.csv")).doesNotContain("access_token_hash");
	}

	/** Task 8.11: invoices, lines and PDFs are part of the export. */
	@Test
	void invoicesAreExported() throws Exception {
		String sponsor = JsonPath.read(mvc.perform(as(post("/api/members"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json("company", "Gasthof Export", "postalCode", "4500", "city", "Solothurn"))).andReturn()
			.getResponse().getContentAsString(), "$.id");
		String invoice = JsonPath.read(mvc.perform(as(post("/api/invoices"), adminA, a)
			.contentType(MediaType.APPLICATION_JSON).content("""
					{"memberId":"%s","title":"Sponsoring 2027","invoiceDate":"2027-01-10","dueDate":"2027-02-10",
					 "lines":[{"description":"Sponsoring","quantity":1,"unitPrice":500}]}""".formatted(sponsor)))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(as(post("/api/invoices/" + invoice + "/issue"), adminA, a)).andExpect(status().isOk());

		// Task 9.11: a payment with allocation is exported, also the other payment tables.
		mvc.perform(as(post("/api/payments/manual"), adminA, a).contentType(MediaType.APPLICATION_JSON)
			.content(json("invoiceId", invoice, "amount", 500, "remark", "Bar Export"))).andExpect(status().isCreated());

		Map<String, String> files = export(adminA, a);

		assertThat(files).containsKeys("payment.csv", "payment_allocation.csv", "payment_import.csv",
				"csv_import_profile.csv", "reminder.csv");
		assertThat(files.get("payment.csv")).contains("Bar Export", "MANUAL");
		assertThat(files.get("invoices.csv")).contains("PAID");
		assertThat(files).containsKeys("invoices.csv", "invoice.csv", "invoice_line.csv", "invoice_member.csv",
				"invoice_run.csv", "pdf/Rechnung-1.pdf");
		assertThat(files.get("invoices.csv")).contains("Gasthof Export", "Sponsoring 2027", "500.00");
		assertThat(files.get("invoice_line.csv")).contains("Sponsoring");
		assertThat(files.keySet().stream().filter(f -> f.startsWith("pdf/"))).hasSize(1);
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
