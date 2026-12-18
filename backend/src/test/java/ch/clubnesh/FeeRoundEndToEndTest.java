package ch.clubnesh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.fixtures.CamtFixture;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.fixtures.PaymentCsvFixtures;
import ch.clubnesh.fixtures.SyntheticClub;
import ch.clubnesh.fixtures.SyntheticCredit;
import ch.clubnesh.support.IntegrationTest;

/**
 * Task 11.2: a whole fee round on the synthetic dataset. Clubdesk import, households confirmed, main and passive run,
 * "Freigeben und versenden", camt import with the references, TWINT bank CSV with suggestions, reminders. At the end
 * every invoice is paid or reminded.
 */
class FeeRoundEndToEndTest extends IntegrationTest {

	private UUID club;
	private String admin;
	private String treasurer;

	@Test
	void wholeFeeRound() throws Exception {
		clock.set(Instant.parse("2026-12-18T10:00:00Z"));
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		createUser("kassier@example.ch", club, Role.TREASURER);
		admin = login("admin@example.ch");
		treasurer = login("kassier@example.ch");
		send(admin, put("/api/club/settings"), json("name", "KUD Folklore", "street", "Vereinsweg 1", "postalCode",
				"4500", "city", "Solothurn", "contactEmail", "kassier@folklore.example.ch"))
			.andExpect(status().isOk());
		String account = id(send(admin, post("/api/club/accounts"), json("label", "Vereinskonto", "iban",
				FixtureFiles.CLUB_QR_IBAN, "holderName", "KUD Folklore", "holderPostalCode", "4500", "holderCity",
				"Solothurn", "referencePrefix", "210000", "isDefault", true)));
		send(admin, put("/api/club/invoice-number"), "{\"nextNumber\":1100}").andExpect(status().isOk());

		// 1. Clubdesk import and fees.
		String imp = id(mvc.perform(as(multipart("/api/member-imports").file(new MockMultipartFile("file",
				"mitglieder.csv", "text/csv", ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8))), admin, club))
			.andExpect(status().isCreated()));
		mvc.perform(as(post("/api/member-imports/" + imp + "/confirm"), admin, club)).andExpect(status().isOk());
		Map<String, String> groups = fees();

		// 2. Confirm the household suggestions.
		String households = get(admin, "/api/households");
		List<String> suggestions = JsonPath.read(households, "$.suggestions[*].id");
		assertThat(suggestions).isNotEmpty();
		for (String s : suggestions) {
			send(admin, post("/api/households/suggestions/" + s + "/confirm"), "").andExpect(status().is2xxSuccessful());
		}
		assertThat(JsonPath.<List<Object>>read(get(admin, "/api/households"), "$.suggestions")).isEmpty();

		// 3. Main run and passive run, previewed and created.
		List<String> mainGroups = List.of(groups.get(SyntheticClub.DECIJI), groups.get(SyntheticClub.PRIPREMNI),
				groups.get(SyntheticClub.PRVI), groups.get(SyntheticClub.REKREATIVNI));
		String preview = send(treasurer, post("/api/fees/preview"),
				"{\"referenceDate\":\"2027-01-01\",\"groupIds\":" + JsonPath.parse(mainGroups).jsonString() + "}")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(preview, "$.reviews[*].reason")).doesNotContain("HOUSEHOLD_SUGGESTION");
		int expectedMain = JsonPath.<List<Object>>read(preview, "$.recipients").size();
		String mainRun = run("Clanarina 2027", mainGroups);
		String passiveRun = run("Passivbeitrag 2027", List.of(groups.get(SyntheticClub.PASIVNI)));
		assertThat(invoicesOf(mainRun)).hasSize(expectedMain);
		assertThat(invoicesOf(passiveRun)).hasSize(9);

		// 4. "Freigeben und versenden" for both runs.
		for (String run : List.of(mainRun, passiveRun)) {
			send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "").andExpect(status().isAccepted());
			assertThat((String) JsonPath.read(get(treasurer, "/api/invoice-runs/" + run), "$.run.status"))
				.isEqualTo("ISSUED");
		}
		deliverMails();
		List<Map<String, Object>> invoices = new ArrayList<>(invoicesOf(mainRun));
		invoices.addAll(invoicesOf(passiveRun));
		invoices.sort((a, b) -> Long.compare(((Number) a.get("number")).longValue(),
				((Number) b.get("number")).longValue()));
		assertThat(invoices).allSatisfy(i -> assertThat(i.get("status")).isEqualTo("ISSUED"));

		// 5. Every invoice i: i % 4 in {0, 1} pays by QR bill (camt), i % 4 == 2 by TWINT, i % 4 == 3 not at all.
		var camtCredits = new ArrayList<SyntheticCredit>();
		var twint = new ArrayList<SyntheticCredit>();
		Map<String, String> twintInvoiceByPhone = new HashMap<>();
		LocalDate day = LocalDate.of(2027, 1, 20);
		for (int i = 0; i < invoices.size(); i++) {
			Map<String, Object> inv = invoices.get(i);
			String id = (String) inv.get("id");
			String total = new BigDecimal(inv.get("total").toString()).setScale(2).toPlainString();
			if (i % 4 <= 1) {
				String reference = JsonPath.read(get(treasurer, "/api/invoices/" + id), "$.reference");
				camtCredits.add(SyntheticCredit.qr(day, total, reference, "Zahler " + i, "QR-" + i));
			}
			else if (i % 4 == 2) {
				String phone = "+417920%05d".formatted(i);
				String member = JsonPath.<List<String>>read(get(treasurer, "/api/invoices/" + id), "$.memberIds").getFirst();
				superuser().sql("UPDATE member SET phone_mobile = ? WHERE id = ?::uuid").params(phone, member).update();
				twint.add(SyntheticCredit.twint(day, total, "Zahler", "Person" + (char) ('A' + i % 26), phone, null));
				twintInvoiceByPhone.put(phone, id);
			}
		}
		byte[] camt = CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN, camtCredits).getBytes(StandardCharsets.UTF_8);
		String camtResult = importFile("CAMT", "camt054.xml", camt, null, null);
		assertThat((Integer) JsonPath.read(camtResult, "$.assignedCount")).isEqualTo(camtCredits.size());
		assertThat((Integer) JsonPath.read(camtResult, "$.reviewCount")).isZero();
		// The same file again changes nothing.
		assertThat((Integer) JsonPath.read(importFile("CAMT", "camt054.xml", camt, null, null), "$.newCount")).isZero();

		String twintResult = importFile("BANK_CSV", "bank.csv",
				PaymentCsvFixtures.bankCsv(twint).getBytes(StandardCharsets.UTF_8), account,
				"{\"dateColumn\":\"Buchungsdatum\",\"creditColumn\":\"Gutschrift\",\"textColumn\":\"Buchungstext\"}");
		assertThat((Integer) JsonPath.read(twintResult, "$.reviewCount")).isEqualTo(twint.size());
		String review = get(treasurer, "/api/payments?review=true");
		List<Map<String, Object>> toReview = JsonPath.read(review, "$");
		assertThat(toReview).hasSize(twint.size());
		for (Map<String, Object> p : toReview) {
			String proposals = get(treasurer, "/api/payments/" + p.get("id") + "/suggestions");
			String top = JsonPath.read(proposals, "$[0].invoiceId");
			assertThat(top).isEqualTo(twintInvoiceByPhone.get((String) p.get("phone")));
			send(treasurer, post("/api/payments/" + p.get("id") + "/allocations"),
					"{\"allocations\":[{\"invoiceId\":\"" + top + "\"}]}").andExpect(status().isOk());
		}
		assertThat(JsonPath.<List<Object>>read(get(treasurer, "/api/payments?review=true"), "$")).isEmpty();

		// 6. After the due date: reminders for everything still open.
		clock.set(Instant.parse("2027-02-10T09:00:00Z"));
		treasurer = login("kassier@example.ch");
		String open = get(treasurer, "/api/open-items?overdue=true");
		List<String> overdue = JsonPath.read(open, "$.items[*].invoiceId");
		int unpaid = (int) java.util.stream.IntStream.range(0, invoices.size()).filter(i -> i % 4 == 3).count();
		assertThat(overdue).hasSize(unpaid);
		String reminders = send(treasurer, post("/api/reminders"),
				"{\"level\":1,\"invoiceIds\":" + JsonPath.parse(overdue).jsonString() + "}")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		int emailed = JsonPath.read(reminders, "$.emailed");
		int print = JsonPath.read(reminders, "$.print");
		assertThat(emailed + print).isEqualTo(unpaid);
		assertThat(deliverMails().stream().filter(m -> m.subject().startsWith("Zahlungserinnerung"))).hasSize(emailed);

		// 7. Every invoice is paid or reminded.
		for (int i = 0; i < invoices.size(); i++) {
			String inv = get(treasurer, "/api/invoices/" + invoices.get(i).get("id"));
			if (i % 4 == 3) {
				assertThat((String) JsonPath.read(inv, "$.state")).isEqualTo("OVERDUE");
				assertThat((Integer) JsonPath.read(inv, "$.reminderLevel")).isEqualTo(1);
			}
			else {
				assertThat((String) JsonPath.read(inv, "$.state")).as("invoice %d", i).isEqualTo("PAID");
			}
		}
		assertThat(new BigDecimal(JsonPath.read(open, "$.totalOpen").toString())).isPositive();
	}

	// ---------------------------------------------------------------- helpers

	private Map<String, String> fees() throws Exception {
		String fees = get(treasurer, "/api/fees");
		Map<String, String> groups = new HashMap<>();
		JsonPath.<List<Map<String, Object>>>read(fees, "$.groups")
			.forEach(g -> groups.put((String) g.get("name"), (String) g.get("id")));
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

	private String run(String title, List<String> groupIds) throws Exception {
		String body = send(treasurer, post("/api/invoice-runs"), """
				{"title":"%s","referenceDate":"2027-01-01","invoiceDate":"2026-12-18","dueDate":"2027-01-31",
				 "groupIds":%s}""".formatted(title, JsonPath.parse(groupIds).jsonString()))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$.run.id");
	}

	private List<Map<String, Object>> invoicesOf(String run) throws Exception {
		return JsonPath.read(get(treasurer, "/api/invoice-runs/" + run), "$.invoices");
	}

	private String importFile(String format, String name, byte[] content, String accountId, String mapping)
			throws Exception {
		var request = multipart("/api/payments/import").file(new MockMultipartFile("file", name, null, content))
			.param("format", format);
		if (accountId != null) {
			request.param("accountId", accountId);
		}
		if (mapping != null) {
			request.param("mapping", mapping);
		}
		return mvc.perform(as(request, treasurer, club)).andExpect(status().isCreated()).andReturn().getResponse()
			.getContentAsString();
	}

	private String get(String token, String path) throws Exception {
		return mvc.perform(as(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path), token, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
