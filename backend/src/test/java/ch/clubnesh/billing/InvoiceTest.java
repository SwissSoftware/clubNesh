package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.jayway.jsonpath.JsonPath;

import net.codecrete.qrbill.generator.Bill;
import net.codecrete.qrbill.generator.GraphicsFormat;
import net.codecrete.qrbill.generator.OutputSize;
import net.codecrete.qrbill.generator.QRBill;

import ch.clubnesh.common.TenantContext;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.support.BillingTest;

/** Tasks 8.3–8.9: runs, drafts, issue and send, PDF with QR bill, downloads, send status, cancellation, overview. */
class InvoiceTest extends BillingTest {

	@Autowired
	InvoiceService invoiceService;

	@Autowired
	InvoiceRunIssuer issuer;

	@Autowired
	TransactionTemplate tx;

	// ---------------------------------------------------------------- 8.3

	@Test
	void mainRun() throws Exception {
		String mother = member("Mara", "Muster", 1986, "Hauptstrasse 5", "mara@example.ch");
		String kid1 = member("Ena", "Muster", 2015, "Hauptstrasse 5", null);
		String kid2 = member("Ivo", "Muster", 2018, "Hauptstr. 5", null);
		join(prvi, mother, null);
		join(pripremni, kid1, null);
		join(deciji, kid2, null);
		String single = member("Sina", "Solo", 1990, "Bergweg 1", "sina@example.ch");
		join(prvi, single, null);

		String created = createRun("Clanarina 2027", deciji, pripremni, prvi);

		assertThat((Integer) JsonPath.read(created, "$.created")).isEqualTo(2);
		String run = JsonPath.read(created, "$.run.id");
		String body = runInvoices(run);
		List<Map<String, Object>> rows = JsonPath.read(body, "$.invoices");
		assertThat(rows).extracting(r -> r.get("recipientName")).containsExactlyInAnyOrder("Mara Muster", "Sina Solo");
		String packageInvoice = JsonPath.<List<String>>read(body, "$.invoices[?(@.recipientName == 'Mara Muster')].id")
			.getFirst();
		invoiceJson(packageInvoice).andExpect(jsonPath("$.total").value(400.0))
			.andExpect(jsonPath("$.recipient.kind").value("HOUSEHOLD"))
			.andExpect(jsonPath("$.lines[0].description").value(Matchers.startsWith("Familienpaket 1 (")))
			.andExpect(jsonPath("$.memberIds", Matchers.containsInAnyOrder(mother, kid1, kid2)))
			.andExpect(jsonPath("$.status").value("DRAFT"));
	}

	@Test
	void runTwice() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		createRun("Clanarina 2027", prvi);
		String b = member("Bea", "Zwei", 1991, "Weg 2", "bea@example.ch");
		join(prvi, b, null);

		String created = createRun("Clanarina 2027", prvi);

		assertThat((Integer) JsonPath.read(created, "$.created")).isEqualTo(1);
		assertThat((Integer) JsonPath.read(created, "$.skippedMembers")).isEqualTo(1);
		String run = JsonPath.read(created, "$.run.id");
		assertThat(JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].recipientName")).containsExactly("Bea Zwei");
	}

	@Test
	void passiveRunSeparately() throws Exception {
		String passive = member("Pia", "Passiv", 1950, "Altweg 3", "pia@example.ch");
		join(pasivni, passive, null);
		String dancer = member("Tom", "Tanz", 1990, "Neuweg 4", "tom@example.ch");
		join(prvi, dancer, null);

		String passiveRun = createRun("Passivbeitrag 2027", pasivni);
		String main = createRun("Clanarina 2027", prvi);

		assertThat(JsonPath.<List<String>>read(runInvoices(JsonPath.read(passiveRun, "$.run.id")),
				"$.invoices[*].recipientName")).containsExactly("Pia Passiv");
		assertThat(JsonPath.<List<String>>read(runInvoices(JsonPath.read(main, "$.run.id")),
				"$.invoices[*].recipientName")).containsExactly("Tom Tanz");
	}

	@Test
	void childWithoutGuardian() throws Exception {
		String kid = member("Mia", "Muster", 2017, "Kinderweg 9", null);
		join(deciji, kid, null);

		String run = JsonPath.read(createRun("Clanarina 2027", deciji), "$.run.id");

		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();
		invoiceJson(id).andExpect(jsonPath("$.recipient.name").value("An die Eltern von Mia Muster"))
			.andExpect(jsonPath("$.recipient.street").value("Kinderweg 9"))
			.andExpect(jsonPath("$.total").value(200.0));
	}

	@Test
	void childWithGuardianGoesToTheGuardian() throws Exception {
		String kid = id(send(admin, post("/api/members"), """
				{"firstName":"Leo","lastName":"Kind","birthDate":"2016-03-01","street":"Kinderweg 9","postalCode":"4500",
				 "city":"Solothurn","guardians":[{"relation":"Mutter","name":"Ana Kind","email":"ana.kind@example.ch"}]}"""));
		join(deciji, kid, null);
		String run = JsonPath.read(createRun("Clanarina 2027", deciji), "$.run.id");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();
		invoiceJson(id).andExpect(jsonPath("$.recipient.name").value("Ana Kind"))
			.andExpect(jsonPath("$.recipient.email").value("ana.kind@example.ch"));
	}

	@Test
	void packageWithLeaderDiscount() throws Exception {
		String mother = member("Lena", "Leiter", 1985, "Tanzweg 7", "lena@example.ch");
		String kid = member("Tia", "Leiter", 2016, "Tanzweg 7", null);
		join(deciji, mother, leader);
		join(deciji, kid, null);

		String run = JsonPath.read(createRun("Clanarina 2027", deciji), "$.run.id");

		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();
		invoiceJson(id).andExpect(jsonPath("$.lines[0].description").value("Familienpaket 1 (Lena, Tia)"))
			.andExpect(jsonPath("$.lines[0].amount").value(400.0))
			.andExpect(jsonPath("$.lines[1].description").value("Rabatt Leiter"))
			.andExpect(jsonPath("$.lines[1].amount").value(-100.0))
			.andExpect(jsonPath("$.total").value(300.0));
	}

	// ---------------------------------------------------------------- 8.4

	@Test
	void manualCorrection() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		send(treasurer, put("/api/invoices/" + id), """
				{"lines":[{"description":"1. Ansambl","quantity":1,"unitPrice":360},
				          {"description":"Kostüm","quantity":1,"unitPrice":50}]}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(410.0))
			.andExpect(jsonPath("$.lines[0].kind").value("GROUP_FEE"))
			.andExpect(jsonPath("$.lines[1].kind").value("MANUAL"));

		String text = pdfText(mvc.perform(as(get("/api/invoices/" + id + "/pdf"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray());
		assertThat(text).contains("Kostüm", "410.00", "ENTWURF");

		mvc.perform(as(delete("/api/invoices/" + id), treasurer, club)).andExpect(status().isNoContent());
	}

	@Test
	void sponsorInvoice() throws Exception {
		String sponsor = id(send(admin, post("/api/members"), json("company", "Gasthof Muster", "street",
				"Gasthofstrasse 1", "postalCode", "4500", "city", "Solothurn", "email", "info@gasthof.example.ch")));

		String id = id(send(treasurer, post("/api/invoices"), """
				{"memberId":"%s","title":"Sponsoring 2027","invoiceDate":"2026-12-18","dueDate":"2027-01-31",
				 "lines":[{"description":"Sponsoring 2027","quantity":1,"unitPrice":500}]}""".formatted(sponsor))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.recipient.name").value("Gasthof Muster")));
		send(treasurer, post("/api/invoices/" + id + "/issue"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.number").value(1100))
			.andExpect(jsonPath("$.reference").value(Matchers.startsWith(PREFIX + "7")))
			.andExpect(jsonPath("$.state").value("OPEN"))
			.andExpect(jsonPath("$.openAmount").value(500.0));
		mvc.perform(as(get("/api/invoices").param("state", "OPEN"), treasurer, club))
			.andExpect(jsonPath("$[*].id", Matchers.contains(id)));
	}

	// ---------------------------------------------------------------- 8.5

	@Test
	void oneClick() throws Exception {
		for (int i = 0; i < 6; i++) {
			// Four with e-mail, two without (to print).
			String m = member("Person" + i, "Nr" + i, 1980 + i, "Strasse " + i, i < 4 ? "p" + i + "@example.ch" : null);
			join(prvi, m, null);
		}
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");

		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "").andExpect(status().isAccepted());

		String body = runInvoices(run);
		assertThat((String) JsonPath.read(body, "$.run.status")).isEqualTo("ISSUED");
		assertThat((Integer) JsonPath.read(body, "$.run.issued")).isEqualTo(6);
		assertThat((Integer) JsonPath.read(body, "$.run.issueDone")).isEqualTo(6);
		assertThat((Integer) JsonPath.read(body, "$.run.print")).isEqualTo(2);
		assertThat(JsonPath.<List<Integer>>read(body, "$.invoices[*].number"))
			.containsExactlyInAnyOrder(1100, 1101, 1102, 1103, 1104, 1105);

		var sent = deliverMails().stream().filter(m -> m.subject().startsWith("Rechnung ")).toList();
		assertThat(sent).hasSize(4).allSatisfy(m -> {
			assertThat(m.attachments()).singleElement().satisfies(a -> assertThat(a).matches("Rechnung-11\\d\\d\\.pdf"));
			assertThat(m.replyTo()).isEqualTo("kassier@folklore.example.ch");
			assertThat(m.body()).contains("CHF 360.00", "31.01.2027");
		});
		assertThat(JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].deliveryStatus"))
			.containsOnly("EMAIL_SENT", "PRINT");

		byte[] print = mvc.perform(as(get("/api/invoice-runs/" + run + "/pdf"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(new PdfReader(print).getNumberOfPages()).isEqualTo(2);
		// The audit log has the run.
		mvc.perform(as(get("/api/audit").param("action", "INVOICE_RUN"), admin, club))
			.andExpect(jsonPath("$.length()").value(1));
	}

	@Test
	void noPaymentAccount() throws Exception {
		superuser().sql("DELETE FROM payment_account WHERE club_id = ?").param(club).update();
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");

		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("NO_DEFAULT_ACCOUNT"))
			.andExpect(jsonPath("$.detail", Matchers.containsString("Vereinseinstellungen")));
		assertThat((String) JsonPath.read(runInvoices(run), "$.run.status")).isEqualTo("DRAFT");
	}

	@Test
	void changeIssuedInvoice() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		send(treasurer, put("/api/invoices/" + id), "{\"title\":\"Anders\"}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("ONLY_CANCEL"));
		mvc.perform(as(delete("/api/invoices/" + id), treasurer, club)).andExpect(status().isConflict());
	}

	@Test
	void parallelIssueHasNoDuplicateNumbers() throws Exception {
		var runs = new ArrayList<UUID>();
		for (int r = 0; r < 3; r++) {
			String g = group("Gruppe " + r, 100);
			for (int i = 0; i < 8; i++) {
				join(g, member("P" + r + i, "Lauf" + r, 1980 + i, "Weg " + r + "-" + i, null), null);
			}
			runs.add(UUID.fromString(JsonPath.read(createRun("Lauf " + r, g), "$.run.id")));
		}
		var pool = Executors.newFixedThreadPool(3);
		var jobs = new ArrayList<Callable<Void>>();
		for (UUID run : runs) {
			jobs.add(() -> {
				TenantContext.runAs(club, () -> issuer.issue(run));
				return null;
			});
		}
		for (var f : pool.invokeAll(jobs)) {
			f.get();
		}
		pool.shutdown();

		List<Long> numbers = superuser().sql("SELECT number FROM invoice WHERE club_id = ? ORDER BY number").param(club)
			.query(Long.class).list();
		assertThat(numbers).hasSize(24).doesNotHaveDuplicates();
		assertThat(numbers.getFirst()).isEqualTo(1100L);
		assertThat(numbers.getLast()).isEqualTo(1123L);
		assertThat(new HashSet<>(superuser().sql("SELECT reference FROM invoice WHERE club_id = ?").param(club)
			.query(String.class).list())).hasSize(24);
	}

	// ---------------------------------------------------------------- 8.6

	@Test
	void pdfWithQrBill() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		byte[] pdf = mvc.perform(as(get("/api/invoices/" + id + "/pdf"), treasurer, club)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsByteArray();

		var reader = new PdfReader(pdf);
		assertThat(reader.getNumberOfPages()).isEqualTo(1);
		String text = new PdfTextExtractor(reader).getTextFromPage(1);
		assertThat(text).contains("KUD Folklore", "Ana Eins", "Rechnungsnummer", "1100", "Zahlbar bis", "31.01.2027",
				"Clanarina 2027", "1. Ansambl", "360.00", "Herzliche Grüsse", "Zahlteil", "Empfangsschein",
				"Kassier Muster");

		// Decode the QR code of the same bill and compare it with the input.
		Bill bill = qrBill(id);
		String decoded = decodeQr(bill);
		Bill parsed = QRBill.decodeQrCodeText(decoded);
		assertThat(parsed.getAccount()).isEqualTo(FixtureFiles.CLUB_QR_IBAN);
		assertThat(parsed.getCreditor().getName()).isEqualTo("Kassier Muster");
		assertThat(parsed.getAmount()).isEqualByComparingTo(new BigDecimal("360.00"));
		assertThat(parsed.getReference()).startsWith(PREFIX + "7").hasSize(27)
			.isEqualTo(JsonPath.read(invoice(id), "$.reference"));
		assertThat(parsed.getUnstructuredMessage()).isEqualTo("Rechnungsnummer: 1100 / Clanarina 2027");
		assertThat(parsed.getDebtor().getName()).isEqualTo("Ana Eins");
	}

	@Test
	void creditorReferenceForNormalIban() throws Exception {
		send(admin, put("/api/club/accounts/" + twintAccount), json("label", "TWINT", "iban", FixtureFiles.TWINT_IBAN,
				"holderName", "KUD Folklore", "holderPostalCode", "4500", "holderCity", "Solothurn", "isDefault", true))
			.andExpect(status().isOk());
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		String reference = JsonPath.read(invoice(id), "$.reference");
		assertThat(reference).startsWith("RF");
		assertThat(PaymentReferences.isValidCreditorReference(reference)).isTrue();
		Bill parsed = QRBill.decodeQrCodeText(decodeQr(qrBill(id)));
		assertThat(parsed.getReference()).isEqualTo(reference);
		assertThat(parsed.getAccount()).isEqualTo(FixtureFiles.TWINT_IBAN);
	}

	// ---------------------------------------------------------------- 8.7

	@Test
	void checkBeforePrinting() throws Exception {
		for (int i = 0; i < 3; i++) {
			join(prvi, member("Post" + i, "Druck", 1980 + i, "Postweg " + i, null), null);
		}
		join(prvi, member("Mail", "Versand", 1985, "Mailweg 1", "mail@example.ch"), null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");

		byte[] print = mvc.perform(as(get("/api/invoice-runs/" + run + "/pdf"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		var reader = new PdfReader(print);
		assertThat(reader.getNumberOfPages()).isEqualTo(3);
		for (int p = 1; p <= 3; p++) {
			assertThat(new PdfTextExtractor(reader).getTextFromPage(p)).contains("Druck").doesNotContain("Versand");
		}
		byte[] all = mvc.perform(as(get("/api/invoice-runs/" + run + "/pdf").param("printOnly", "false"), treasurer, club))
			.andReturn().getResponse().getContentAsByteArray();
		assertThat(new PdfReader(all).getNumberOfPages()).isEqualTo(4);
		byte[] zip = mvc.perform(as(get("/api/invoice-runs/" + run + "/zip"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		assertThat(ch.clubnesh.support.ExportFiles.read(zip)).hasSize(4);
	}

	// ---------------------------------------------------------------- 8.8

	@Test
	void undeliverableEmail() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "falsch@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		mails.failNext(3);
		for (int attempt = 0; attempt < 3; attempt++) {
			outbox.sendPending();
			clock.advance(java.time.Duration.ofMinutes(20));
		}

		invoiceJson(id).andExpect(jsonPath("$.deliveryStatus").value("EMAIL_FAILED"))
			.andExpect(jsonPath("$.deliveryError").value(Matchers.containsString("550")));
		assertThat((Integer) JsonPath.read(runInvoices(run), "$.run.failed")).isEqualTo(1);

		send(treasurer, post("/api/invoices/" + id + "/resend"), json("email", "ana@example.ch"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.deliveryStatus").value("EMAIL_QUEUED"));
		assertThat(deliverMails()).anySatisfy(m -> assertThat(m.to()).isEqualTo("ana@example.ch"));
		invoiceJson(id).andExpect(jsonPath("$.deliveryStatus").value("EMAIL_SENT"));

		send(treasurer, post("/api/invoices/" + id + "/to-print"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.deliveryStatus").value("PRINT"));
	}

	// ---------------------------------------------------------------- 8.9

	@Test
	void cancelAfterLeaving() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String id = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		send(treasurer, post("/api/invoices/" + id + "/cancel"), "{}").andExpect(status().isBadRequest());
		send(treasurer, post("/api/invoices/" + id + "/cancel"), json("reason", "Austritt")).andExpect(status().isOk())
			.andExpect(jsonPath("$.state").value("CANCELLED"))
			.andExpect(jsonPath("$.number").value(1100))
			.andExpect(jsonPath("$.cancelReason").value("Austritt"));
		mvc.perform(as(get("/api/invoices").param("state", "OPEN"), treasurer, club)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(as(get("/api/audit").param("action", "INVOICE_CANCELLED"), admin, club))
			.andExpect(jsonPath("$.length()").value(1));
		// The number is never given again.
		String b = member("Bea", "Zwei", 1991, "Weg 2", "bea@example.ch");
		join(prvi, b, null);
		String run2 = JsonPath.read(createRun("Clanarina 2027 Nachtrag", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run2 + "/issue"), "");
		assertThat(JsonPath.<List<Integer>>read(runInvoices(run2), "$.invoices[*].number")).doesNotContain(1100);
	}

	@Test
	void overdueInvoices() throws Exception {
		String a = member("Ana", "Eins", 1990, "Weg 1", "ana@example.ch");
		join(prvi, a, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");

		mvc.perform(as(get("/api/invoices").param("state", "OVERDUE"), treasurer, club)).andExpect(jsonPath("$.length()").value(0));
		clock.set(Instant.parse("2027-02-01T09:00:00Z"));
		// Sessions expire after 30 days without use.
		treasurer = login("kassier@example.ch");
		mvc.perform(as(get("/api/invoices").param("state", "OVERDUE"), treasurer, club))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].recipientName").value("Ana Eins"));
		String csv = new String(mvc.perform(as(get("/api/invoices/export").param("state", "OVERDUE"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
		assertThat(csv.lines()).hasSize(2);
		assertThat(csv).contains("Ana Eins", "OVERDUE", "1100");
	}

	// ---------------------------------------------------------------- missing e-mail (check-missing-invoice-emails)

	@Test
	void runSplitsDraftsByEmailAndPost() throws Exception {
		String withEmail = member("Ana", "Mail", 1990, "Weg 1", "ana@example.ch");
		String withoutEmail = member("Bea", "Ohne", 1991, "Weg 2", null);
		String byPost = id(send(admin, post("/api/members"), json("firstName", "Cleo", "lastName", "Post", "birthDate",
				"1992-06-01", "street", "Weg 3", "postalCode", "4500", "city", "Solothurn", "shipping", "POST"))
			.andExpect(status().isCreated()));
		join(prvi, withEmail, null);
		join(prvi, withoutEmail, null);
		join(prvi, byPost, null);

		String created = createRun("Clanarina 2027", prvi);

		assertThat((Integer) JsonPath.read(created, "$.missingEmail")).isEqualTo(1);
		String run = JsonPath.read(created, "$.run.id");
		String detail = runInvoices(run);
		assertThat((Integer) JsonPath.read(detail, "$.run.draftEmails")).isEqualTo(1);
		assertThat((Integer) JsonPath.read(detail, "$.run.draftPrint")).isEqualTo(2);
		List<String> missing = JsonPath.read(missingEmailList(run), "$[*].recipientName");
		assertThat(missing).containsExactly("Bea Ohne");
	}

	@Test
	void addingAnAddressInTheDraftRemovesItFromTheList() throws Exception {
		String withoutEmail = member("Bea", "Ohne", 1991, "Weg 2", null);
		String other = member("Dora", "Auch", 1993, "Weg 4", null);
		join(prvi, withoutEmail, null);
		join(prvi, other, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		assertThat(JsonPath.<List<String>>read(missingEmailList(run), "$[*].id")).hasSize(2);
		String draft = JsonPath.<List<String>>read(missingEmailList(run), "$[?(@.recipientName == 'Bea Ohne')].id")
			.getFirst();

		send(treasurer, put("/api/invoices/" + draft), "{\"recipientEmail\":\"bea@example.ch\"}")
			.andExpect(status().isOk());

		assertThat(JsonPath.<List<String>>read(missingEmailList(run), "$[*].recipientName")).containsExactly("Dora Auch");
		String detail = runInvoices(run);
		assertThat((Integer) JsonPath.read(detail, "$.run.draftEmails")).isEqualTo(1);
		assertThat((Integer) JsonPath.read(detail, "$.run.draftPrint")).isEqualTo(1);
		// The unfiltered list still has both drafts.
		assertThat(JsonPath.<List<String>>read(detail, "$.invoices[*].id")).hasSize(2);
	}

	private String missingEmailList(String run) throws Exception {
		return mvc.perform(as(get("/api/invoices?runId=" + run + "&missingEmail=true"), treasurer, club))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
	}

	// ---------------------------------------------------------------- helpers

	private org.springframework.test.web.servlet.ResultActions invoiceJson(String id) throws Exception {
		return mvc.perform(as(get("/api/invoices/" + id), treasurer, club)).andExpect(status().isOk());
	}

	private Bill qrBill(String id) {
		return TenantContext.callAs(club, () -> tx.execute(s -> {
			var inv = invoiceService.get(UUID.fromString(id));
			return InvoicePdf.bill(inv, inv.snapshot(), inv.reference(), inv.total());
		}));
	}

	/** Renders the payment part as PNG and reads the QR code like a banking app. */
	private static String decodeQr(Bill bill) throws Exception {
		bill.getFormat().setOutputSize(OutputSize.QR_CODE_WITH_QUIET_ZONE);
		bill.getFormat().setGraphicsFormat(GraphicsFormat.PNG);
		bill.getFormat().setResolution(300);
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(QRBill.generate(bill)));
		var bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
		return new QRCodeReader().decode(bitmap, Map.of(DecodeHintType.PURE_BARCODE, Boolean.FALSE,
				DecodeHintType.TRY_HARDER, Boolean.TRUE)).getText();
	}

	private static String pdfText(byte[] pdf) throws Exception {
		return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
	}

}
