package ch.clubnesh.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.common.CsvReader;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.SyntheticClub;
import ch.clubnesh.support.IntegrationTest;

/** Task 4.7: CSV export and the ClubNesh import profile. */
class MemberExportTest extends IntegrationTest {

	UUID club;
	String admin;

	@BeforeEach
	void importClub() throws Exception {
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
		importFile(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8));
	}

	@Test
	void exportOfAGroup() throws Exception {
		UUID group = superuser().sql("SELECT id FROM training_group WHERE club_id = ? AND name = ?")
			.params(club, SyntheticClub.DECIJI).query(UUID.class).single();
		byte[] csv = mvc.perform(as(get("/api/members/export").param("groupId", group.toString()), admin, club))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", "attachment; filename=\"mitglieder-2027-01-10.csv\""))
			.andReturn().getResponse().getContentAsByteArray();

		assertThat(csv).startsWith(0xEF, 0xBB, 0xBF);
		var read = CsvReader.read(csv);
		assertThat(read.header()).contains("Mitgliedernummer", "Nachname", "[Gruppen]", "[Id]", "Haushalt",
				"Erziehungsberechtigte 1 Name", "Zusatzfeld: Schuhgrösse");
		int ids = read.header().indexOf("[Id]");
		var expected = SyntheticClub.members().stream().filter(m -> m.inGroup(SyntheticClub.DECIJI))
			.map(m -> String.valueOf(m.clubdeskId())).toList();
		assertThat(read.rows()).extracting(r -> r.get(ids)).containsExactlyInAnyOrderElementsOf(expected);
	}

	@Test
	void roundTrip() throws Exception {
		byte[] csv = mvc.perform(as(get("/api/members/export"), admin, club)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();

		mvc.perform(as(multipart("/api/member-imports").file(new MockMultipartFile("file", "export.csv", "text/csv", csv)),
				admin, club))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.profile").value("CLUBNESH"))
			.andExpect(jsonPath("$.created").value(0))
			.andExpect(jsonPath("$.updated").value(0))
			.andExpect(jsonPath("$.errors.length()").value(0))
			.andExpect(jsonPath("$.unchanged").value(146));
	}

	@Test
	void roundTripWithEditsGoesBack() throws Exception {
		// An edited export updates the member by its number.
		String member = superuser().sql("SELECT number::text FROM member WHERE club_id = ? ORDER BY number LIMIT 1")
			.param(club).query(String.class).single();
		byte[] csv = mvc.perform(as(get("/api/members/export"), admin, club)).andReturn().getResponse()
			.getContentAsByteArray();
		var read = CsvReader.read(csv);
		int city = read.header().indexOf("Ort");
		var sb = new StringBuilder(String.join(",", read.header().stream().map(h -> "\"" + h + "\"").toList())).append('\n');
		for (var row : read.rows()) {
			var fields = new java.util.ArrayList<>(row.fields());
			if (fields.get(0).equals(member)) {
				fields.set(city, "Neustadt");
			}
			sb.append(String.join(",", fields.stream().map(f -> "\"" + f.replace("\"", "\"\"") + "\"").toList())).append('\n');
		}
		mvc.perform(as(multipart("/api/member-imports").file(new MockMultipartFile("file", "export.csv", "text/csv",
				sb.toString().getBytes(StandardCharsets.UTF_8))), admin, club))
			.andExpect(jsonPath("$.updated").value(1))
			.andExpect(jsonPath("$.changes[0].changes[0]").value("Ort"));
	}

	private void importFile(byte[] content) throws Exception {
		String id = JsonPath.read(mvc.perform(as(multipart("/api/member-imports")
			.file(new MockMultipartFile("file", "mitglieder.csv", "text/csv", content)), admin, club))
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club).contentType(MediaType.APPLICATION_JSON))
			.andExpect(status().isOk());
	}

}
