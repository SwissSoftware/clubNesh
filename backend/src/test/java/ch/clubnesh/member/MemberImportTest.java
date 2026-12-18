package ch.clubnesh.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.common.CsvReader;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.SyntheticClub;
import ch.clubnesh.fixtures.SyntheticMember;
import ch.clubnesh.support.IntegrationTest;

/** Tasks 4.5 and 4.6: import pipeline and Clubdesk profile, with the synthetic Clubdesk export. */
class MemberImportTest extends IntegrationTest {

	UUID club;
	String admin;
	List<SyntheticMember> members = SyntheticClub.members();

	@BeforeEach
	void club() throws Exception {
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void importWithErrors() throws Exception {
		int invalidRow = rowOf(m -> m.scenario().equals("invalid"));
		upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)).andExpect(status().isCreated())
			.andExpect(jsonPath("$.profile").value("CLUBDESK"))
			.andExpect(jsonPath("$.rows").value(147))
			.andExpect(jsonPath("$.importable").value(146))
			.andExpect(jsonPath("$.created").value(146))
			.andExpect(jsonPath("$.errors.length()").value(1))
			.andExpect(jsonPath("$.errors[0].line").value(invalidRow))
			.andExpect(jsonPath("$.errors[0].errors.Nachname").value("Bitte Nachname oder Firma angeben."));
		// Nothing is written before the confirmation.
		assertThat(superuser().sql("SELECT count(*) FROM member").query(Long.class).single()).isZero();
	}

	@Test
	void confirmImport() throws Exception {
		String id = id(upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DONE"))
			.andExpect(jsonPath("$.created").value(146))
			.andExpect(jsonPath("$.errorCount").value(1))
			.andExpect(jsonPath("$.errors[0].line").value(rowOf(m -> m.scenario().equals("invalid"))))
			.andExpect(jsonPath("$.userEmail").value("admin@example.ch"));

		assertThat(count("SELECT count(*) FROM member")).isEqualTo(146);
		assertThat(count("SELECT count(*) FROM member WHERE status = 'PASSIVE'"))
			.isEqualTo(members.stream().filter(m -> m.passive() && !m.scenario().equals("invalid")).count());
		// The protocol stays, the file does not; the import is audited.
		mvc.perform(as(get("/api/member-imports"), admin, club)).andExpect(jsonPath("$[0].id").value(id));
		assertThat(count("SELECT count(*) FROM member_import WHERE content IS NOT NULL")).isZero();
		assertThat(count("SELECT count(*) FROM audit_event WHERE action = 'MEMBER_IMPORT'")).isEqualTo(1);
		// Households were detected after the import.
		assertThat(count("SELECT count(*) FROM household")).isPositive();
		// Confirming twice does not import twice.
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isConflict());
	}

	@Test
	void skippedLinesAreNotImported() throws Exception {
		String id = id(upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"skipLines\":[2,3]}")).andExpect(jsonPath("$.created").value(144))
			.andExpect(jsonPath("$.skipped").value(2));
	}

	@Test
	void windows1252WithSemicolonsAndDuplicates() throws Exception {
		String csv = "Nachname;Vorname;Geburtsdatum;Ort\r\nMüller;Hans;01.02.1980;Zürich\r\nMüller;Hans;01.02.1980;Bern\r\n";
		upload(csv.getBytes(CsvReader.WINDOWS_1252)).andExpect(jsonPath("$.charset").value("windows-1252"))
			.andExpect(jsonPath("$.separator").value(";"))
			.andExpect(jsonPath("$.created").value(2))
			.andExpect(jsonPath("$.changes[0].name").value("Müller Hans"))
			.andExpect(jsonPath("$.duplicates.length()").value(1))
			.andExpect(jsonPath("$.duplicates[0].line").value(3))
			.andExpect(jsonPath("$.duplicates[0].duplicateOf").value("Zeile 2"));
	}

	@Test
	void unknownFormat() throws Exception {
		upload("Name,Telefon\nX,1\n".getBytes(StandardCharsets.UTF_8)).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.file").exists());
	}

	@Test
	void discardPreview() throws Exception {
		String id = id(upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)));
		mvc.perform(as(delete("/api/member-imports/" + id), admin, club)).andExpect(status().isNoContent());
		assertThat(count("SELECT count(*) FROM member_import")).isZero();
	}

	// ---------------------------------------------------------------- Clubdesk profile (4.6)

	@Test
	void groupsWithFunction() throws Exception {
		importAll(ClubdeskCsvFixture.csv());
		var president = members.stream()
			.filter(m -> m.groups().stream().anyMatch(g -> "Präsident(in)".equals(g.function())))
			.findFirst().orElseThrow();
		UUID id = memberId(president);
		assertThat(superuser().sql("""
				SELECT g.name || coalesce(' / ' || f.name, '') FROM group_membership m JOIN training_group g ON g.id = m.group_id
				LEFT JOIN group_function f ON f.id = m.function_id WHERE m.member_id = ? ORDER BY g.name""")
			.param(id).query(String.class).list())
			.containsExactly("1. Ansambl / Umetnicki Rukovodilac", "Rekreativni Ansambl", "Vorstand / Präsident(in)");
		// Missing groups were created once each.
		assertThat(superuser().sql("SELECT name FROM training_group WHERE club_id = ? ORDER BY name").param(club)
			.query(String.class).list())
			.containsExactlyInAnyOrder(SyntheticClub.DECIJI, SyntheticClub.PRIPREMNI, SyntheticClub.PRVI,
					SyntheticClub.REKREATIVNI, SyntheticClub.PASIVNI, SyntheticClub.VORSTAND, SyntheticClub.SPONSOREN);
	}

	@Test
	void splitRemarks() throws Exception {
		var child = members.stream().filter(m -> m.remarks().startsWith("Mama: ") && m.remarks().contains("Schuhgrösse"))
			.findFirst().orElseThrow();
		var adjusted = new SyntheticMember(child.clubdeskId(), child.lastName(), child.firstName(), child.company(),
				child.street(), child.postalCode(), child.city(), child.phonePrivate(), child.phoneMobile(),
				child.salutation(), child.gender(), child.birthDate(), child.email(), child.groups(), child.passive(),
				child.remarks() + "\nAllergie: Nüsse", child.shipping(), child.website(), child.role(), child.scenario());
		importAll(ClubdeskCsvFixture.csv(List.of(adjusted), m -> m));

		UUID id = memberId(child);
		String mother = child.remarks().lines().findFirst().orElseThrow().substring("Mama: ".length());
		mvc.perform(as(get("/api/members/" + id), admin, club))
			.andExpect(jsonPath("$.guardians.length()").value(1))
			.andExpect(jsonPath("$.guardians[0].relation").value("Mutter"))
			.andExpect(jsonPath("$.guardians[0].name").value(mother))
			.andExpect(jsonPath("$.customFields['Schuhgrösse']").value(Matchers.matchesPattern("\\d+")))
			// Unknown keys stay in the remarks.
			.andExpect(jsonPath("$.remarks").value("Allergie: Nüsse"));
		mvc.perform(as(get("/api/custom-fields"), admin, club))
			.andExpect(jsonPath("$[0].name").value("Schuhgrösse"))
			.andExpect(jsonPath("$[0].type").value("NUMBER"));
	}

	@Test
	void motherWhoIsAMemberIsLinked() throws Exception {
		importAll(ClubdeskCsvFixture.csv());
		// In P1 households the mother is a member herself; the child's guardian points to her.
		var child = members.stream().filter(m -> m.scenario().equals("P1-0 child")).findFirst().orElseThrow();
		assertThat(superuser().sql("SELECT count(*) FROM guardian WHERE member_id = ? AND linked_member_id IS NOT NULL AND name IS NULL")
			.param(memberId(child)).query(Long.class).single()).isEqualTo(1);
	}

	@Test
	void repeatedImportUpdates() throws Exception {
		importAll(ClubdeskCsvFixture.csv());
		long before = count("SELECT count(*) FROM member");

		// The same file again: nothing new, nothing changed.
		upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8))
			.andExpect(jsonPath("$.created").value(0))
			.andExpect(jsonPath("$.updated").value(0))
			.andExpect(jsonPath("$.unchanged").value(146));

		// New mobile numbers: recognized by the Clubdesk ID and shown as changed.
		String changed = ClubdeskCsvFixture.csv(members, m -> m.phoneMobile().isEmpty() ? m
				: new SyntheticMember(m.clubdeskId(), m.lastName(), m.firstName(), m.company(), m.street(),
						m.postalCode(), m.city(), m.phonePrivate(), "079 000 " + m.clubdeskId() % 100 + " 00",
						m.salutation(), m.gender(), m.birthDate(), m.email(), m.groups(), m.passive(), m.remarks(),
						m.shipping(), m.website(), m.role(), m.scenario()));
		long withPhone = members.stream().filter(m -> !m.phoneMobile().isEmpty() && !m.scenario().equals("invalid")).count();
		String id = id(upload(changed.getBytes(StandardCharsets.UTF_8))
			.andExpect(jsonPath("$.created").value(0))
			.andExpect(jsonPath("$.updated").value((int) withPhone))
			.andExpect(jsonPath("$.changes[0].changes", Matchers.contains("Telefon Mobil"))));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM member")).isEqualTo(before);
		assertThat(count("SELECT count(*) FROM member WHERE phone_mobile LIKE '079 000 %'")).isEqualTo(withPhone);
	}

	@Test
	void manualSeparationSurvivesImport() throws Exception {
		importAll(ClubdeskCsvFixture.csv());
		var overview = mvc.perform(as(get("/api/households"), admin, club)).andReturn().getResponse().getContentAsString();
		String household = JsonPath.read(overview, "$.households[0].id");
		String member = JsonPath.read(overview, "$.households[0].members[0].id");
		int size = JsonPath.<List<?>>read(overview, "$.households[0].members").size();
		mvc.perform(as(delete("/api/households/" + household + "/members/" + member), admin, club)).andExpect(status().isOk());

		String id = id(upload(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isOk());

		assertThat(superuser().sql("SELECT household_id FROM household_member WHERE member_id = ?::uuid").param(member)
			.query(UUID.class).optional()).isEmpty();
		if (size > 2) {
			assertThat(count("SELECT count(*) FROM household_member WHERE household_id = '" + household + "'"))
				.isEqualTo(size - 1);
		}
	}

	@Test
	void remarkKeysCanBeChanged() throws Exception {
		mvc.perform(as(get("/api/member-imports/remark-keys"), admin, club)).andExpect(jsonPath("$.length()").value(3));
		mvc.perform(as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/member-imports/remark-keys"),
				admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("[{\"key\":\"Mama\",\"target\":\"GUARDIAN\",\"value\":\"Mutter\"}]"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		upload("Nachname,Bemerkungen\nMuster,\"Mama: Ana Muster\nSchuhgrösse: 38\"\n".getBytes(StandardCharsets.UTF_8));
		String id = JsonPath.read(mvc.perform(as(get("/api/member-imports"), admin, club)).andReturn().getResponse()
			.getContentAsString(), "$.length()").toString();
		assertThat(id).isEqualTo("0");
		String preview = superuser().sql("SELECT id::text FROM member_import").query(String.class).single();
		mvc.perform(as(post("/api/member-imports/" + preview + "/confirm"), admin, club)).andExpect(status().isOk());
		assertThat(superuser().sql("SELECT remarks FROM member").query(String.class).single()).isEqualTo("Schuhgrösse: 38");
	}

	@Test
	void groupParser() {
		assertThat(MemberColumns.parseGroups("Vorstand (Präsident(in)), 1. Ansambl (Umetnicki Rukovodilac), Rekreativni Ansambl"))
			.containsExactly(new MemberColumns.GroupRef("Vorstand", "Präsident(in)"),
					new MemberColumns.GroupRef("1. Ansambl", "Umetnicki Rukovodilac"),
					new MemberColumns.GroupRef("Rekreativni Ansambl", null));
		assertThat(MemberColumns.parseGroups("")).isEmpty();
	}

	// ---------------------------------------------------------------- helpers

	private ResultActions upload(byte[] content) throws Exception {
		return mvc.perform(as(multipart("/api/member-imports")
			.file(new MockMultipartFile("file", "mitglieder.csv", "text/csv", content)), admin, club));
	}

	private void importAll(String csv) throws Exception {
		String id = id(upload(csv.getBytes(StandardCharsets.UTF_8)).andExpect(status().isCreated()));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isOk());
	}

	private UUID memberId(SyntheticMember m) {
		return superuser().sql("SELECT id FROM member WHERE club_id = ? AND external_id = ?")
			.params(club, String.valueOf(m.clubdeskId())).query(UUID.class).single();
	}

	private long count(String sql) {
		return superuser().sql(sql).query(Long.class).single();
	}

	private int rowOf(java.util.function.Predicate<SyntheticMember> p) {
		for (int i = 0; i < members.size(); i++) {
			if (p.test(members.get(i))) {
				return i + 2;
			}
		}
		throw new IllegalStateException();
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
