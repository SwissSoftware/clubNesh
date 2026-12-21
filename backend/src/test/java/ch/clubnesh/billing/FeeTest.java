package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.SyntheticClub;
import ch.clubnesh.support.IntegrationTest;

/**
 * Tasks 7.2, 7.4, 7.5 and 7.6: fee rules via the API, the regression with the synthetic dataset in the structure of the
 * real export, and the preview.
 */
class FeeTest extends IntegrationTest {

	UUID club;
	String admin;
	String treasurer;

	@BeforeEach
	void club() throws Exception {
		// The Clubdesk export is imported before the reference date of the run.
		clock.set(Instant.parse("2026-12-18T10:00:00Z"));
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		createUser("kassier@example.ch", club, Role.TREASURER);
		admin = login("admin@example.ch");
		treasurer = login("kassier@example.ch");
	}

	@Test
	void packagesOfTheClub() throws Exception {
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 1\",\"amount\":400,\"adults\":1}")
			.andExpect(status().isCreated());
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 2\",\"amount\":600,\"adults\":2}")
			.andExpect(status().isCreated());
		send(treasurer, put("/api/fees/settings"), "{\"childMaxAge\":16,\"adultMinAge\":18,\"leaderDiscount\":100}")
			.andExpect(status().isOk());
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"Deciji Ansambl\"}"));
		send(treasurer, put("/api/fees/groups/" + group), "{\"annualFee\":200}").andExpect(status().isOk())
			.andExpect(jsonPath("$.annualFee").value(200.0));
		String function = id(send(admin, post("/api/functions"), "{\"name\":\"Leiter\",\"leader\":true}"));
		send(treasurer, put("/api/fees/functions/" + function), "{\"fee\":100}").andExpect(status().isOk());

		mvc.perform(as(get("/api/fees"), treasurer, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.packages[*].name", Matchers.contains("Familienpaket 1", "Familienpaket 2")))
			.andExpect(jsonPath("$.packages[*].adults", Matchers.contains(1, 2)))
			.andExpect(jsonPath("$.settings.childMaxAge").value(16))
			.andExpect(jsonPath("$.settings.leaderDiscount").value(100.0))
			.andExpect(jsonPath("$.groups[0].annualFee").value(200.0))
			.andExpect(jsonPath("$.functions[0].fee").value(100.0));

		// Validation and roles.
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 1\",\"amount\":500,\"adults\":3}")
			.andExpect(status().isBadRequest());
		send(treasurer, put("/api/fees/settings"), "{\"childMaxAge\":18,\"adultMinAge\":18,\"leaderDiscount\":0}")
			.andExpect(status().isBadRequest());
		createUser("trainer@example.ch", club, Role.TRAINER);
		mvc.perform(as(get("/api/fees"), login("trainer@example.ch"), club)).andExpect(status().isForbidden());
	}

	/** Task 7.4 and "Vorschau Hauptlauf". */
	@Test
	void mainRunWithTheSyntheticDataset() throws Exception {
		Map<String, String> groups = importSyntheticClubWithFees();

		String body = preview("2027-01-01", groups.get(SyntheticClub.DECIJI), groups.get(SyntheticClub.PRIPREMNI),
				groups.get(SyntheticClub.PRVI), groups.get(SyntheticClub.REKREATIVNI))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.totals.packages[0].name").value("Familienpaket 1"))
			.andExpect(jsonPath("$.totals.packages[0].count").value(SyntheticClub.EXPECTED_FAMILY_PACKAGE_1))
			.andExpect(jsonPath("$.totals.packages[1].name").value("Familienpaket 2"))
			.andExpect(jsonPath("$.totals.packages[1].count").value(SyntheticClub.EXPECTED_FAMILY_PACKAGE_2))
			.andExpect(jsonPath("$.totals.individualChildren").value(SyntheticClub.EXPECTED_SINGLE_CHILD_INVOICES))
			.andExpect(jsonPath("$.totals.functionFees").value(Matchers.greaterThan(0)))
			.andExpect(jsonPath("$.totals.total").exists())
			.andReturn().getResponse().getContentAsString();

		// No member is both in a package and billed individually.
		List<List<String>> memberLists = JsonPath.read(body, "$.recipients[*].members[*].id");
		List<String> all = new ArrayList<>();
		JsonPath.<List<List<Map<String, Object>>>>read(body, "$.recipients[*].members")
			.forEach(list -> list.forEach(m -> all.add((String) m.get("id"))));
		assertThat(new HashSet<>(all)).hasSameSizeAs(all);
		assertThat(memberLists).isNotEmpty();
		// Leader discount inside a package ("Familienpaket 1" with a leading mother).
		assertThat(JsonPath.<List<String>>read(body, "$.recipients[*].lines[?(@.kind == 'LEADER_DISCOUNT')].description"))
			.contains("Rabatt Leiter");
		// Unconfirmed households with mixed last names are listed for review.
		assertThat(JsonPath.<List<String>>read(body, "$.reviews[*].reason")).contains("HOUSEHOLD_SUGGESTION");
		// The preview stores nothing.
		assertThat(superuser().sql("SELECT count(*) FROM audit_event WHERE club_id = ? AND action LIKE 'INVOICE%'")
			.param(club).query(Long.class).single()).isZero();
	}

	@Test
	void separateRunForPassiveMembers() throws Exception {
		Map<String, String> groups = importSyntheticClubWithFees();

		preview("2027-01-01", groups.get(SyntheticClub.PASIVNI))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients.length()").value(9))
			.andExpect(jsonPath("$.recipients[*].rule", Matchers.everyItem(Matchers.is("INDIVIDUAL"))))
			.andExpect(jsonPath("$.recipients[*].total", Matchers.everyItem(Matchers.is(100.0))))
			.andExpect(jsonPath("$.totals.packages[*].count", Matchers.everyItem(Matchers.is(0))))
			.andExpect(jsonPath("$.totals.total").value(900.0));
	}

	@Test
	void previewNeedsDateAndGroups() throws Exception {
		send(treasurer, post("/api/fees/preview"), "{\"groupIds\":[]}").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.referenceDate").exists());
	}

	// ---------------------------------------------------------------- missing e-mail (check-missing-invoice-emails)

	@Test
	void householdWithEmailAtTheRecipientIsNotMissing() throws Exception {
		String group = groupWithFeesAndPackages();
		String father = person("Goran", "Haus", "1980-02-01", "Hausweg 1", null, "EMAIL");
		String mother = person("Vesna", "Haus", "1984-05-01", "Hausweg 1", "vesna@example.ch", "EMAIL");
		String kid = person("Lara", "Haus", "2016-05-01", "Hausweg 1", null, "EMAIL");
		join(group, father);
		join(group, mother);
		join(group, kid);

		preview("2027-01-01", group).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients.length()").value(1))
			.andExpect(jsonPath("$.recipients[0].rule").value("PACKAGE"))
			.andExpect(jsonPath("$.missingEmail.length()").value(0));
	}

	/**
	 * Task 8.12, "Haushalt ohne festgelegten Empfänger": the father has no e-mail and the higher individual fees (so
	 * the package covers him first), yet the invoice goes to the younger mother with e-mail.
	 */
	@Test
	void householdWithoutChosenRecipientGoesToOldestAdultWithEmail() throws Exception {
		String group = groupWithFeesAndPackages();
		String second = id(send(admin, post("/api/groups"), "{\"name\":\"Rekreativni Ansambl\"}"));
		send(treasurer, put("/api/fees/groups/" + second), "{\"annualFee\":200}").andExpect(status().isOk());
		String father = person("Goran", "Haus", "1980-02-01", "Hausweg 1", null, "EMAIL");
		String mother = person("Vesna", "Haus", "1984-05-01", "Hausweg 1", "vesna@example.ch", "EMAIL");
		String kid = person("Lara", "Haus", "2016-05-01", "Hausweg 1", null, "EMAIL");
		join(group, father);
		join(second, father);
		join(group, mother);
		join(group, kid);
		assertThat(superuser().sql("SELECT count(*) FROM household WHERE club_id = ? AND recipient_member_id IS NULL")
			.param(club).query(Long.class).single()).isEqualTo(1L);

		preview("2027-01-01", group, second).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients.length()").value(1))
			.andExpect(jsonPath("$.recipients[0].rule").value("PACKAGE"))
			.andExpect(jsonPath("$.recipients[0].recipient.id").value(mother))
			.andExpect(jsonPath("$.missingEmail.length()").value(0));
	}

	@Test
	void singleMemberWithoutEmailIsListed() throws Exception {
		String group = groupWithFeesAndPackages();
		String solo = person("Sina", "Solo", "1990-06-01", "Bergweg 1", null, "EMAIL");
		join(group, solo);

		preview("2027-01-01", group).andExpect(status().isOk())
			.andExpect(jsonPath("$.missingEmail.length()").value(1))
			.andExpect(jsonPath("$.missingEmail[0].rule").value("INDIVIDUAL"))
			.andExpect(jsonPath("$.missingEmail[0].recipient.id").value(solo))
			.andExpect(jsonPath("$.missingEmail[0].recipient.name").value("Sina Solo"))
			.andExpect(jsonPath("$.missingEmail[0].members[0].id").value(solo))
			// The fee is unchanged.
			.andExpect(jsonPath("$.recipients[0].total").value(360.0))
			.andExpect(jsonPath("$.reviews.length()").value(0));
	}

	@Test
	void childWithGuardianEmailIsNotMissing() throws Exception {
		String group = groupWithFeesAndPackages();
		String kid = id(send(admin, post("/api/members"), """
				{"firstName":"Leo","lastName":"Kind","birthDate":"2016-03-01","street":"Kinderweg 9","postalCode":"4500",
				 "city":"Solothurn","shipping":"EMAIL",
				 "guardians":[{"relation":"Mutter","name":"Ana Kind","email":"ana.kind@example.ch"}]}"""));
		join(group, kid);

		preview("2027-01-01", group).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients[0].child").value(true))
			.andExpect(jsonPath("$.missingEmail.length()").value(0));
	}

	@Test
	void shippingByPostIsNotMissing() throws Exception {
		String group = groupWithFeesAndPackages();
		String post = person("Paul", "Post", "1970-06-01", "Postweg 3", null, "POST");
		join(group, post);

		preview("2027-01-01", group).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients.length()").value(1))
			.andExpect(jsonPath("$.missingEmail.length()").value(0));
	}

	/** Task 7.6: a trainer in "Pripremni Ansambl" who also dances in "1. Ansambl" only owes the leader fee. */
	@Test
	void trainerDancingInAnotherGroupOnlyPaysLeaderFee() throws Exception {
		String prvi = groupWithFeesAndPackages();
		String pripremni = id(send(admin, post("/api/groups"), "{\"name\":\"Pripremni Ansambl\"}"));
		send(treasurer, put("/api/fees/groups/" + pripremni), "{\"annualFee\":200}").andExpect(status().isOk());
		String trainer = id(send(admin, post("/api/functions"), "{\"name\":\"Trainer\",\"leader\":true}"));
		send(treasurer, put("/api/fees/functions/" + trainer), "{\"fee\":100}").andExpect(status().isOk());
		String lena = person("Lena", "Leiter", "1986-04-01", "Leiterweg 2", "lena@example.ch", "EMAIL");
		send(admin, post("/api/groups/" + pripremni + "/members"), "{\"memberId\":\"" + lena + "\",\"functionId\":\""
				+ trainer + "\",\"validFrom\":\"2026-09-01\"}")
			.andExpect(status().isCreated());
		join(prvi, lena);

		preview("2027-01-01", pripremni, prvi).andExpect(status().isOk())
			.andExpect(jsonPath("$.recipients.length()").value(1))
			.andExpect(jsonPath("$.recipients[0].total").value(100.0))
			.andExpect(jsonPath("$.recipients[0].lines.length()").value(1))
			.andExpect(jsonPath("$.recipients[0].lines[0].description").value("Leiterbeitrag"));
	}

	private String groupWithFeesAndPackages() throws Exception {
		String group = id(send(admin, post("/api/groups"), "{\"name\":\"1. Ansambl\"}"));
		send(treasurer, put("/api/fees/groups/" + group), "{\"annualFee\":360}").andExpect(status().isOk());
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 1\",\"amount\":400,\"adults\":1}");
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 2\",\"amount\":600,\"adults\":2}");
		send(treasurer, put("/api/fees/settings"), "{\"childMaxAge\":16,\"adultMinAge\":18,\"leaderDiscount\":100}");
		return group;
	}

	private String person(String first, String last, String birthDate, String street, String email, String shipping)
			throws Exception {
		return id(send(admin, post("/api/members"), json("firstName", first, "lastName", last, "birthDate", birthDate,
				"street", street, "postalCode", "4500", "city", "Solothurn", "email", email, "shipping", shipping))
			.andExpect(status().isCreated()));
	}

	private void join(String group, String member) throws Exception {
		send(admin, post("/api/groups/" + group + "/members"),
				"{\"memberId\":\"" + member + "\",\"validFrom\":\"2026-09-01\"}")
			.andExpect(status().isCreated());
	}

	// ---------------------------------------------------------------- helpers

	/** Imports the synthetic Clubdesk file and enters the club's values (200/280/360/200, leader 100, 400/600, 100). */
	private Map<String, String> importSyntheticClubWithFees() throws Exception {
		String id = id(mvc.perform(as(multipart("/api/member-imports").file(new MockMultipartFile("file",
				"mitglieder.csv", "text/csv", ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8))), admin, club))
			.andExpect(status().isCreated()));
		mvc.perform(as(post("/api/member-imports/" + id + "/confirm"), admin, club)).andExpect(status().isOk());

		String fees = mvc.perform(as(get("/api/fees"), treasurer, club)).andReturn().getResponse().getContentAsString();
		Map<String, String> groups = new java.util.HashMap<>();
		List<Map<String, Object>> list = JsonPath.read(fees, "$.groups");
		list.forEach(g -> groups.put((String) g.get("name"), (String) g.get("id")));
		Map<String, Integer> amounts = Map.of(SyntheticClub.DECIJI, 200, SyntheticClub.PRIPREMNI, 280,
				SyntheticClub.PRVI, 360, SyntheticClub.REKREATIVNI, 200, SyntheticClub.PASIVNI, 100);
		for (var e : amounts.entrySet()) {
			send(treasurer, put("/api/fees/groups/" + groups.get(e.getKey())), "{\"annualFee\":" + e.getValue() + "}")
				.andExpect(status().isOk());
		}
		String leader = JsonPath.<List<String>>read(fees,
				"$.functions[?(@.name == '" + SyntheticClub.LEADER + "')].id").getFirst();
		send(admin, put("/api/functions/" + leader), json("name", SyntheticClub.LEADER, "leader", true))
			.andExpect(status().isOk());
		send(treasurer, put("/api/fees/functions/" + leader), "{\"fee\":100}").andExpect(status().isOk());
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 1\",\"amount\":400,\"adults\":1}");
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 2\",\"amount\":600,\"adults\":2}");
		send(treasurer, put("/api/fees/settings"), "{\"childMaxAge\":16,\"adultMinAge\":18,\"leaderDiscount\":100}");
		return groups;
	}

	private ResultActions preview(String date, String... groupIds) throws Exception {
		return send(treasurer, post("/api/fees/preview"), "{\"referenceDate\":\"" + date + "\",\"groupIds\":[\""
				+ String.join("\",\"", groupIds) + "\"]}");
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
