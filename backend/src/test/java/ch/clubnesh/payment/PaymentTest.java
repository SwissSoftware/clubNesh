package ch.clubnesh.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.fixtures.CamtFixture;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.fixtures.PaymentCsvFixtures;
import ch.clubnesh.fixtures.SyntheticCredit;
import ch.clubnesh.support.BillingTest;

/** Tasks 9.2 to 9.9: import, reconciliation, cash payments, open items and reminders. */
class PaymentTest extends BillingTest {

	private static final LocalDate DAY = LocalDate.of(2027, 2, 10);

	/** An issued single invoice; returns [id, reference]. */
	private String[] issued(String member, int amount) throws Exception {
		String id = id(send(treasurer, post("/api/invoices"), """
				{"memberId":"%s","title":"Clanarina 2027","invoiceDate":"2026-12-18","dueDate":"2027-01-31",
				 "lines":[{"description":"Beitrag","quantity":1,"unitPrice":%d}]}""".formatted(member, amount)));
		String body = send(treasurer, post("/api/invoices/" + id + "/issue"), "").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
		return new String[] { id, JsonPath.read(body, "$.reference") };
	}

	private String[] issued(int amount) throws Exception {
		return issued(member("Ana" + amount, "Muster", 1985, "Weg " + amount, "ana" + amount + "@example.ch"), amount);
	}

	private ResultActions importFile(String format, String name, byte[] content, String accountId, String mapping)
			throws Exception {
		var request = multipart("/api/payments/import").file(new MockMultipartFile("file", name, null, content))
			.param("format", format);
		if (accountId != null) {
			request.param("accountId", accountId);
		}
		if (mapping != null) {
			request.param("mapping", mapping);
		}
		return mvc.perform(as(request, treasurer, club));
	}

	private ResultActions camt(List<SyntheticCredit> credits) throws Exception {
		return importFile("CAMT", "camt054.xml",
				CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN, credits).getBytes(StandardCharsets.UTF_8), null, null);
	}

	private ResultActions invoiceJson(String id) throws Exception {
		return mvc.perform(as(get("/api/invoices/" + id), treasurer, club)).andExpect(status().isOk());
	}

	private String review() throws Exception {
		return mvc.perform(as(get("/api/payments").param("review", "true"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
	}

	private long payments() {
		return superuser().sql("SELECT count(*) FROM payment WHERE club_id = ?").param(club).query(Long.class).single();
	}

	// ---------------------------------------------------------------- 9.2 camt

	@Test
	void accountRecognized() throws Exception {
		String[] a = issued(200);
		String[] b = issued(360);

		camt(List.of(SyntheticCredit.qr(DAY, "200.00", a[1], "Muster Ana", "QR-1"),
				SyntheticCredit.qr(DAY, "360.00", b[1], "Muster Bea", "QR-2")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.accountId").value(clubAccount))
			.andExpect(jsonPath("$.newCount").value(2))
			.andExpect(jsonPath("$.assignedCount").value(2));

		// The bank fee (debit) is not stored.
		assertThat(payments()).isEqualTo(2);
		mvc.perform(as(get("/api/payments"), treasurer, club))
			.andExpect(jsonPath("$[*].accountId", Matchers.everyItem(Matchers.is(clubAccount))))
			.andExpect(jsonPath("$[*].source", Matchers.everyItem(Matchers.is("CAMT"))));
	}

	@Test
	void unknownAccount() throws Exception {
		String foreign = "CH5604835012345678009";
		importFile("CAMT", "fremd.xml", CamtFixture.camt054(foreign,
				List.of(SyntheticCredit.qr(DAY, "200.00", FixtureFiles.EXAMPLE_QR_REFERENCE, "X", "Q-1")))
			.getBytes(StandardCharsets.UTF_8), null, null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("UNKNOWN_ACCOUNT"))
			.andExpect(jsonPath("$.detail", Matchers.containsString("CH56 0483 5012 3456 7800 9")));
		assertThat(payments()).isZero();
	}

	@Test
	void invalidFile() throws Exception {
		importFile("CAMT", "rechnung.pdf", "%PDF-1.7 kein camt".getBytes(StandardCharsets.UTF_8), null, null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail", Matchers.containsString("camt")));
		assertThat(payments()).isZero();
		mvc.perform(as(get("/api/payment-imports"), treasurer, club)).andExpect(jsonPath("$.length()").value(0));
	}

	// ---------------------------------------------------------------- 9.3 bank CSV

	@Test
	void firstImportWithMapping() throws Exception {
		String[] inv = issued(1600);
		byte[] csv = PaymentCsvFixtures.bankCsv(List.of(SyntheticCredit.qr(DAY, "1600.00", inv[1], "Probst Jonas", null),
				SyntheticCredit.twint(DAY, "80.00", "Muster", "Ana", "+41791001001", null)))
			.getBytes(StandardCharsets.UTF_8);

		importFile("BANK_CSV", "bank.csv", csv, clubAccount, null).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("MAPPING_REQUIRED"));

		String preview = mvc.perform(as(multipart("/api/payments/import/preview")
			.file(new MockMultipartFile("file", "bank.csv", null, csv)).param("accountId", clubAccount), treasurer, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.header[0]").value("Buchungsdatum"))
			.andExpect(jsonPath("$.mapping.creditColumn").value("Gutschrift"))
			.andExpect(jsonPath("$.credits.length()").value(2))
			.andReturn().getResponse().getContentAsString();
		String mapping = JsonPath.parse(JsonPath.<Object>read(preview, "$.mapping")).jsonString();

		importFile("BANK_CSV", "bank.csv", csv, clubAccount, mapping).andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(2))
			.andExpect(jsonPath("$.assignedCount").value(1))
			.andExpect(jsonPath("$.reviewCount").value(1));
		// "1'600.00"
		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("PAID")).andExpect(jsonPath("$.paid").value(1600.0));

		// The mapping is saved for this account: the next file needs none.
		byte[] next = PaymentCsvFixtures.bankCsv(
				List.of(SyntheticCredit.twint(DAY.plusDays(1), "200.00", "Beispiel", "Mila", "+41791001002", null)))
			.getBytes(StandardCharsets.UTF_8);
		importFile("BANK_CSV", "bank2.csv", next, clubAccount, null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(1));
		String twint = review();
		assertThat(JsonPath.<List<String>>read(twint, "$[*].phone")).contains("+41791001001", "+41791001002");
		assertThat(JsonPath.<List<String>>read(twint, "$[*].payerName")).contains("MUSTER, ANA");
	}

	// ---------------------------------------------------------------- 9.4 RaiseNow

	@Test
	void collectivePayoutOnStatement() throws Exception {
		String[] a = issued(200);
		String[] b = issued(160);
		byte[] raiseNow = PaymentCsvFixtures.raiseNowCsv(List.of(
				new SyntheticCredit(DAY, new BigDecimal("200.00"), null, null, "Ana Muster", null, null, null,
						"+41791001001", "ana@example.ch", null, "rn-1"),
				new SyntheticCredit(DAY, new BigDecimal("100.00"), null, null, "Bea Muster", null, null, null, null,
						"bea@example.ch", null, "rn-2"),
				new SyntheticCredit(DAY, new BigDecimal("60.00"), null, null, "Bea Muster", null, null, null, null,
						"bea@example.ch", null, "rn-3")))
			.getBytes(StandardCharsets.UTF_8);

		String result = importFile("RAISENOW", "raisenow.csv", raiseNow, twintAccount, null)
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(3))
			.andReturn().getResponse().getContentAsString();
		String importId = JsonPath.read(result, "$.importId");
		List<String> ids = JsonPath.read(mvc.perform(as(get("/api/payments").param("importId", importId), treasurer, club))
			.andReturn().getResponse().getContentAsString(), "$[*].id");
		for (String p : ids) {
			String payment = mvc.perform(as(get("/api/payments/" + p), treasurer, club)).andReturn().getResponse()
				.getContentAsString();
			String target = ((Number) JsonPath.read(payment, "$.amount")).intValue() == 200 ? a[0] : b[0];
			send(treasurer, post("/api/payments/" + p + "/allocations"),
					"{\"allocations\":[{\"invoiceId\":\"" + target + "\"}]}").andExpect(status().isOk());
		}
		invoiceJson(a[0]).andExpect(jsonPath("$.state").value("PAID"));
		invoiceJson(b[0]).andExpect(jsonPath("$.state").value("PAID"));

		camt(List.of(SyntheticCredit.raiseNowPayout(DAY.plusDays(5), "360.00", "RN-PAYOUT-1")))
			.andExpect(jsonPath("$.newCount").value(1))
			.andExpect(jsonPath("$.payoutCount").value(1))
			.andExpect(jsonPath("$.reviewCount").value(0));
		assertThat(JsonPath.<List<Object>>read(review(), "$")).isEmpty();
		mvc.perform(as(get("/api/payments"), treasurer, club))
			.andExpect(jsonPath("$[?(@.kind == 'COLLECTIVE_PAYOUT')].allocations.length()").value(0));
		String payout = JsonPath.<List<String>>read(mvc.perform(as(get("/api/payments"), treasurer, club)).andReturn()
			.getResponse().getContentAsString(), "$[?(@.kind == 'COLLECTIVE_PAYOUT')].id").getFirst();
		send(treasurer, post("/api/payments/" + payout + "/allocations"),
				"{\"allocations\":[{\"invoiceId\":\"" + a[0] + "\"}]}").andExpect(status().isConflict());
		// Paid stays 200, not 400.
		invoiceJson(a[0]).andExpect(jsonPath("$.paid").value(200.0));
	}

	// ---------------------------------------------------------------- 9.5 PayPal

	@Test
	void payPalFee() throws Exception {
		String[] inv = issued(200);
		byte[] csv = PaymentCsvFixtures.payPalCsv(List.of(new SyntheticCredit(DAY, new BigDecimal("200.00"),
				new BigDecimal("6.20"), null, "Ana Muster", null, null, null, null, "ana@example.ch", null, "PP-1")))
			.getBytes(StandardCharsets.UTF_8);

		importFile("PAYPAL", "paypal.csv", csv, null, null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(1));
		String p = JsonPath.<List<String>>read(review(), "$[*].id").getFirst();
		send(treasurer, post("/api/payments/" + p + "/allocations"),
				"{\"allocations\":[{\"invoiceId\":\"" + inv[0] + "\"}]}").andExpect(status().isOk())
			.andExpect(jsonPath("$.fee").value(6.2))
			.andExpect(jsonPath("$.method").value("paypal"));
		invoiceJson(inv[0]).andExpect(jsonPath("$.paid").value(200.0)).andExpect(jsonPath("$.state").value("PAID"));
	}

	// ---------------------------------------------------------------- 9.6 pipeline

	@Test
	void fileImportedTwice() throws Exception {
		var credits = new java.util.ArrayList<SyntheticCredit>();
		for (int i = 0; i < 25; i++) {
			credits.add(SyntheticCredit.qr(DAY, "10.00", null, "Person " + i, "TX-" + i));
		}
		camt(credits).andExpect(jsonPath("$.newCount").value(25));

		camt(credits).andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(0))
			.andExpect(jsonPath("$.duplicateCount").value(25))
			.andExpect(jsonPath("$.message", Matchers.startsWith("0 neue Zahlungen, 25 bereits vorhanden")));
		assertThat(payments()).isEqualTo(25);

		// Without transaction ID the hash of account, date, amount, reference and payer counts.
		byte[] csv = PaymentCsvFixtures.bankCsv(List.of(SyntheticCredit.twint(DAY, "80.00", "Muster", "Ana", "+41791001001", null),
				SyntheticCredit.twint(DAY, "80.00", "Muster", "Ana", "+41791001001", null)))
			.getBytes(StandardCharsets.UTF_8);
		String mapping = "{\"dateColumn\":\"Buchungsdatum\",\"creditColumn\":\"Gutschrift\",\"textColumn\":\"Buchungstext\"}";
		importFile("BANK_CSV", "b.csv", csv, clubAccount, mapping).andExpect(jsonPath("$.newCount").value(2));
		importFile("BANK_CSV", "b.csv", csv, clubAccount, null).andExpect(jsonPath("$.newCount").value(0))
			.andExpect(jsonPath("$.duplicateCount").value(2));
	}

	@Test
	void exactPartialAndOverpayment() throws Exception {
		String[] exact = issued(200);
		String[] partial = issued(600);
		String[] over = issued(360);

		camt(List.of(SyntheticCredit.qr(DAY, "200.00", exact[1], "A", "T-1"),
				SyntheticCredit.qr(DAY, "200.00", partial[1], "B", "T-2"),
				SyntheticCredit.qr(DAY, "400.00", over[1], "C", "T-3"),
				SyntheticCredit.qr(DAY, "250.00", FixtureFiles.EXAMPLE_QR_REFERENCE, "Clubdesk Person", "T-4")))
			.andExpect(jsonPath("$.assignedCount").value(2))
			.andExpect(jsonPath("$.reviewCount").value(2));

		invoiceJson(exact[0]).andExpect(jsonPath("$.state").value("PAID"))
			.andExpect(jsonPath("$.lastPaymentDate").value("2027-02-10"));
		invoiceJson(partial[0]).andExpect(jsonPath("$.state").value("PARTIAL"))
			.andExpect(jsonPath("$.openAmount").value(400.0));
		invoiceJson(over[0]).andExpect(jsonPath("$.state").value("PAID")).andExpect(jsonPath("$.paid").value(360.0));
		String review = review();
		assertThat(JsonPath.<List<String>>read(review, "$[*].reviewReason"))
			.containsExactlyInAnyOrder("OVERPAYMENT", "FOREIGN_REFERENCE");
		assertThat(JsonPath.<List<Double>>read(review, "$[?(@.reviewReason == 'OVERPAYMENT')].remainder"))
			.containsExactly(40.0);
	}

	@Test
	void undoWrongFile() throws Exception {
		String[] inv = issued(200);
		String importId = JsonPath.read(camt(List.of(SyntheticCredit.qr(DAY, "200.00", inv[1], "A", "T-1")))
			.andReturn().getResponse().getContentAsString(), "$.importId");
		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("PAID"));

		send(treasurer, post("/api/payment-imports/" + importId + "/undo"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.undoneAt").isNotEmpty());

		assertThat(payments()).isZero();
		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("OPEN")).andExpect(jsonPath("$.paid").value(0.0));
		mvc.perform(as(get("/api/payment-imports"), treasurer, club))
			.andExpect(jsonPath("$[0].undoneAt").isNotEmpty())
			.andExpect(jsonPath("$[0].userEmail").value("kassier@example.ch"));
		send(treasurer, post("/api/payment-imports/" + importId + "/undo"), "").andExpect(status().isConflict());
		// The file can be imported again.
		camt(List.of(SyntheticCredit.qr(DAY, "200.00", inv[1], "A", "T-1"))).andExpect(jsonPath("$.newCount").value(1));
	}

	// ---------------------------------------------------------------- 9.7 suggestions and manual allocation

	@Test
	void twintWithPhoneNumber() throws Exception {
		String mother = member("Mara", "Muster", 1985, "Hauptstrasse 5", "mara@example.ch");
		superuser().sql("UPDATE member SET phone_mobile = '079 100 10 01' WHERE id = ?::uuid").param(mother).update();
		String kid = member("Ena", "Muster", 2016, "Hauptstrasse 5", null);
		send(admin, post("/api/households"), "{\"memberIds\":[\"" + mother + "\",\"" + kid + "\"]}");
		String[] kidInvoice = issued(kid, 200);
		issued(200);
		issued(80);

		importFile("BANK_CSV", "bank.csv", PaymentCsvFixtures.bankCsv(List.of(
				SyntheticCredit.twint(DAY, "80.00", "Muster", "Mara", "+41791001001", null)))
			.getBytes(StandardCharsets.UTF_8), clubAccount,
				"{\"dateColumn\":\"Buchungsdatum\",\"creditColumn\":\"Gutschrift\",\"textColumn\":\"Buchungstext\"}");
		String p = JsonPath.<List<String>>read(review(), "$[*].id").getFirst();

		mvc.perform(as(get("/api/payments/" + p + "/suggestions"), treasurer, club))
			.andExpect(jsonPath("$[0].invoiceId").value(kidInvoice[0]))
			.andExpect(jsonPath("$[0].reasons", Matchers.hasItem("PHONE")));
		// One click: the open amount of the invoice, at most the payment.
		send(treasurer, post("/api/payments/" + p + "/allocations"),
				"{\"allocations\":[{\"invoiceId\":\"" + kidInvoice[0] + "\"}]}").andExpect(status().isOk())
			.andExpect(jsonPath("$.remainder").value(0.0));
		invoiceJson(kidInvoice[0]).andExpect(jsonPath("$.state").value("PARTIAL"))
			.andExpect(jsonPath("$.openAmount").value(120.0));
		assertThat(JsonPath.<List<Object>>read(review(), "$")).isEmpty();
	}

	@Test
	void nameAndAmountWithoutPhone() throws Exception {
		String m = member("Jonas", "Probst", 1980, "Weg 9", null);
		String[] inv = issued(m, 360);
		issued(360);
		camt(List.of(SyntheticCredit.qr(DAY, "360.00", null, "PROBST JONAS", "T-9")));
		String p = JsonPath.<List<String>>read(review(), "$[*].id").getFirst();
		mvc.perform(as(get("/api/payments/" + p + "/suggestions"), treasurer, club))
			.andExpect(jsonPath("$[0].invoiceId").value(inv[0]))
			.andExpect(jsonPath("$[0].reasons", Matchers.contains("NAME", "AMOUNT")))
			.andExpect(jsonPath("$[0].score").value(3.0));
	}

	@Test
	void undoAllocation() throws Exception {
		String[] inv = issued(200);
		camt(List.of(SyntheticCredit.qr(DAY, "200.00", inv[1], "A", "T-1")));
		String p = JsonPath.<List<String>>read(mvc.perform(as(get("/api/payments"), treasurer, club)).andReturn()
			.getResponse().getContentAsString(), "$[*].id").getFirst();

		mvc.perform(as(delete("/api/payments/" + p + "/allocations/" + inv[0]), treasurer, club))
			.andExpect(status().isOk());

		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("OPEN"));
		assertThat(JsonPath.<List<String>>read(review(), "$[*].id")).containsExactly(p);
		// Settle with reason, e.g. a donation.
		send(treasurer, post("/api/payments/" + p + "/settle"), "{}").andExpect(status().isBadRequest());
		send(treasurer, post("/api/payments/" + p + "/settle"), json("reason", "Spende")).andExpect(status().isOk());
		assertThat(JsonPath.<List<Object>>read(review(), "$")).isEmpty();
	}

	@Test
	void installmentsByTwint() throws Exception {
		String[] inv = issued(600);
		var credits = List.of(SyntheticCredit.twint(DAY, "200.00", "Muster", "Ana", "+41791001001", null),
				SyntheticCredit.twint(DAY.plusDays(30), "200.00", "Muster", "Ana", "+41791001001", null),
				SyntheticCredit.twint(DAY.plusDays(60), "200.00", "Muster", "Ana", "+41791001001", null));
		importFile("BANK_CSV", "bank.csv", PaymentCsvFixtures.bankCsv(credits).getBytes(StandardCharsets.UTF_8),
				clubAccount, "{\"dateColumn\":\"Buchungsdatum\",\"creditColumn\":\"Gutschrift\",\"textColumn\":\"Buchungstext\"}");

		List<String> ids = JsonPath.read(review(), "$[*].id");
		assertThat(ids).hasSize(3);
		for (String p : ids) {
			send(treasurer, post("/api/payments/" + p + "/allocations"),
					"{\"allocations\":[{\"invoiceId\":\"" + inv[0] + "\",\"amount\":200}]}").andExpect(status().isOk());
		}
		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("PAID"))
			.andExpect(jsonPath("$.lastPaymentDate").value("2027-04-11"));
	}

	@Test
	void oneTransferForTwoInvoices() throws Exception {
		String[] a = issued(200);
		String[] b = issued(160);
		camt(List.of(SyntheticCredit.qr(DAY, "400.00", null, "Familie Muster", "T-1")));
		String p = JsonPath.<List<String>>read(review(), "$[*].id").getFirst();

		send(treasurer, post("/api/payments/" + p + "/allocations"), """
				{"allocations":[{"invoiceId":"%s"},{"invoiceId":"%s"}]}""".formatted(a[0], b[0]))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.allocations.length()").value(2))
			.andExpect(jsonPath("$.remainder").value(40.0))
			.andExpect(jsonPath("$.reviewReason").value("OVERPAYMENT"));
		send(treasurer, post("/api/payments/" + p + "/allocations"),
				"{\"allocations\":[{\"invoiceId\":\"" + a[0] + "\",\"amount\":40}]}").andExpect(status().isBadRequest());
	}

	// ---------------------------------------------------------------- 9.8 cash and open items

	@Test
	void cashAtTraining() throws Exception {
		String[] inv = issued(200);

		send(treasurer, post("/api/payments/manual"), """
				{"invoiceId":"%s","bookingDate":"2026-12-18","amount":200,"remark":"Bar am Training"}""".formatted(inv[0]))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.source").value("MANUAL"))
			.andExpect(jsonPath("$.method").value("cash"))
			.andExpect(jsonPath("$.message").value("Bar am Training"));

		invoiceJson(inv[0]).andExpect(jsonPath("$.state").value("PAID"));
		mvc.perform(as(get("/api/payments").param("invoiceId", inv[0]), treasurer, club))
			.andExpect(jsonPath("$[0].source").value("MANUAL"));
	}

	@Test
	void sumOfOpenFees() throws Exception {
		issued(200);
		String[] partial = issued(600);
		issued(360);
		String[] paid = issued(100);
		send(treasurer, post("/api/payments/manual"), json("invoiceId", partial[0], "amount", 250));
		send(treasurer, post("/api/payments/manual"), json("invoiceId", paid[0], "amount", 100));

		mvc.perform(as(get("/api/open-items"), treasurer, club))
			.andExpect(jsonPath("$.count").value(3))
			.andExpect(jsonPath("$.totalOpen").value(910.0));
		clock.set(Instant.parse("2027-02-10T09:00:00Z"));
		treasurer = login("kassier@example.ch");
		mvc.perform(as(get("/api/open-items").param("overdue", "true"), treasurer, club))
			.andExpect(jsonPath("$.count").value(3))
			.andExpect(jsonPath("$.items[0].daysOverdue").value(10))
			.andExpect(jsonPath("$.items[0].state").value("OVERDUE"));
		mvc.perform(as(get("/api/open-items").param("reminderLevel", "1"), treasurer, club))
			.andExpect(jsonPath("$.count").value(0));
	}

	// ---------------------------------------------------------------- 9.9 reminders

	@Test
	void firstReminder() throws Exception {
		var ids = new java.util.ArrayList<String>();
		for (int i = 0; i < 12; i++) {
			String m = member("P" + i, "Mahnung", 1980 + i, "Weg " + i, i < 8 ? "p" + i + "@example.ch" : null);
			ids.add(issued(m, 200)[0]);
		}
		deliverMails();
		clock.set(Instant.parse("2027-02-10T09:00:00Z"));
		treasurer = login("kassier@example.ch");

		String result = send(treasurer, post("/api/reminders"),
				"{\"level\":1,\"invoiceIds\":" + JsonPath.parse(ids).jsonString() + "}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.emailed").value(8))
			.andExpect(jsonPath("$.print").value(4))
			.andExpect(jsonPath("$.skipped.length()").value(0))
			.andReturn().getResponse().getContentAsString();

		var sent = deliverMails().stream().filter(m -> m.subject().startsWith("Zahlungserinnerung")).toList();
		assertThat(sent).hasSize(8).allSatisfy(m -> {
			assertThat(m.attachments()).singleElement().satisfies(a -> assertThat(a).startsWith("Zahlungserinnerung-"));
			assertThat(m.body()).contains("CHF 200.00");
		});
		byte[] print = mvc.perform(as(get("/api/reminders/batches/" + JsonPath.read(result, "$.batchId") + "/pdf"),
				treasurer, club)).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(new PdfReader(print).getNumberOfPages()).isEqualTo(4);
		invoiceJson(ids.getFirst()).andExpect(jsonPath("$.reminderLevel").value(1));
		mvc.perform(as(get("/api/open-items").param("reminderLevel", "1"), treasurer, club))
			.andExpect(jsonPath("$.count").value(12))
			.andExpect(jsonPath("$.items[0].lastReminderDate").value("2027-02-10"));
		assertThat(JsonPath.<List<String>>read(mvc.perform(as(get("/api/reminders").param("invoiceId", ids.getFirst()),
				treasurer, club)).andReturn().getResponse().getContentAsString(), "$[*].deliveryStatus"))
			.containsExactly("EMAIL_SENT");

		// The same invoices again on level 1: already reminded. Level 2 (Mahnung) works.
		send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + ids.getFirst() + "\"]}")
			.andExpect(jsonPath("$.skipped[0].reason").value("WRONG_LEVEL"));
		send(treasurer, post("/api/reminders"), "{\"level\":2,\"invoiceIds\":[\"" + ids.getFirst() + "\"]}")
			.andExpect(jsonPath("$.emailed").value(1));
		assertThat(deliverMails()).anySatisfy(m -> assertThat(m.subject()).startsWith("Mahnung"));
	}

	@Test
	void paidInvoiceIsNotReminded() throws Exception {
		String[] a = issued(200);
		String[] b = issued(160);
		clock.set(Instant.parse("2027-02-10T09:00:00Z"));
		treasurer = login("kassier@example.ch");
		// Paid between selection and sending.
		send(treasurer, post("/api/payments/manual"), json("invoiceId", a[0], "amount", 200));

		send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + a[0] + "\",\"" + b[0] + "\"]}")
			.andExpect(jsonPath("$.emailed").value(1))
			.andExpect(jsonPath("$.skipped[0].invoiceId").value(a[0]))
			.andExpect(jsonPath("$.skipped[0].reason").value("NOT_OPEN"));
		invoiceJson(a[0]).andExpect(jsonPath("$.reminderLevel").value(0));
	}

	@Test
	void neverRemind() throws Exception {
		String m = member("Nina", "Nie", 1970, "Weg 1", "nina@example.ch");
		superuser().sql("UPDATE member SET never_remind = true WHERE id = ?::uuid").param(m).update();
		String[] inv = issued(m, 200);
		String[] notDue = issued(100);
		superuser().sql("UPDATE invoice SET due_date = '2027-03-31' WHERE id = ?::uuid").param(notDue[0]).update();
		clock.set(Instant.parse("2027-02-10T09:00:00Z"));
		treasurer = login("kassier@example.ch");

		send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + inv[0] + "\",\"" + notDue[0] + "\"]}")
			.andExpect(jsonPath("$.emailed").value(0))
			.andExpect(jsonPath("$.skipped[?(@.invoiceId == '" + inv[0] + "')].reason").value("NEVER_REMIND"))
			.andExpect(jsonPath("$.skipped[?(@.invoiceId == '" + notDue[0] + "')].reason").value("NOT_OVERDUE"));
	}

}
