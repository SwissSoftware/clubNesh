package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.fixtures.CamtFixture;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.ClubdeskInvoiceCsvFixture;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.fixtures.SyntheticCredit;
import ch.clubnesh.support.BillingTest;
import net.codecrete.qrbill.generator.Bill;
import net.codecrete.qrbill.generator.GraphicsFormat;
import net.codecrete.qrbill.generator.OutputSize;
import net.codecrete.qrbill.generator.QRBill;

/**
 * Change import-clubdesk-invoices, tasks 3.3 and 4.1 to 5.2: upload with preview, confirmation, undo, the API and how
 * imported invoices behave in billing and reconciliation. The club of {@link BillingTest} starts at number 1100 with
 * the QR-IBAN account (prefix 210000) as default.
 */
class InvoiceImportTest extends BillingTest {

	private static final LocalDate DAY = LocalDate.of(2026, 12, 20);

	@Autowired
	InvoiceService invoiceService;

	@Autowired
	InvoiceImportCleanupJob cleanupJob;

	@Autowired
	TransactionTemplate tx;

	// ---------------------------------------------------------------- 4.1 upload and preview

	/** Spec "Gültige Datei" and "Vorschau vor dem Import". */
	@Test
	void validFileShowsAPreviewWithoutWriting() throws Exception {
		String body = upload(ClubdeskInvoiceCsvFixture.csv(), null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.rows").value(ClubdeskInvoiceCsvFixture.ROWS))
			.andExpect(jsonPath("$.newCount").value(ClubdeskInvoiceCsvFixture.NEW))
			.andExpect(jsonPath("$.skipped").value(1))
			.andExpect(jsonPath("$.errors").value(1))
			.andExpect(jsonPath("$.conflicts").value(0))
			.andExpect(jsonPath("$.alreadyImported").value(0))
			.andExpect(jsonPath("$.noMember").value(ClubdeskInvoiceCsvFixture.NEW))
			.andExpect(jsonPath("$.openTotal").value(2390.00))
			.andExpect(jsonPath("$.accountId").value(clubAccount))
			.andExpect(jsonPath("$.accountHolderName").value("Kassier Muster"))
			.andReturn().getResponse().getContentAsString();
		assertThat(this.<String>line(body, 1204, "action")).isEqualTo("SKIPPED");
		assertThat(this.<List<String>>line(body, 1204, "messages")).containsExactly("Status nicht übernommen: Entwurf");
		assertThat(this.<String>line(body, 1209, "action")).isEqualTo("ERROR");
		assertThat(this.<List<String>>line(body, 1209, "messages"))
			.containsExactly("Die Prüfziffer der Referenznummer ist falsch.");
		assertThat(count("SELECT count(*) FROM invoice")).isZero();
		assertThat(count("SELECT count(*) FROM payment")).isZero();

		// The preview can be loaded again.
		mvc.perform(as(get("/api/invoice-imports/" + JsonPath.read(body, "$.id") + "/preview"), treasurer, club))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.newCount").value(ClubdeskInvoiceCsvFixture.NEW));
	}

	/** Spec "Nummer schon von ClubNesh vergeben". */
	@Test
	void numberAlreadyIssuedByClubNeshIsAConflict() throws Exception {
		String m = member("Ana", "Eigen", 1990, "Weg 1", "ana@example.ch");
		String id = id(send(treasurer, post("/api/invoices"), """
				{"memberId":"%s","title":"Clanarina 2027","invoiceDate":"2026-12-18","dueDate":"2027-01-31",
				 "lines":[{"description":"Beitrag","quantity":1,"unitPrice":100}]}""".formatted(m)));
		send(treasurer, post("/api/invoices/" + id + "/issue"), "").andExpect(jsonPath("$.number").value(1100));

		var rows = List.of(ClubdeskInvoiceCsvFixture.person("1100", "Trainerjacke", "85.00", "Gestellt", "85.00",
				"Muster", "Ana", ClubdeskInvoiceCsvFixture.ID_JACKET));
		String body = upload(ClubdeskInvoiceCsvFixture.csv(rows), null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.conflicts").value(1))
			.andExpect(jsonPath("$.newCount").value(0))
			.andReturn().getResponse().getContentAsString();
		assertThat(this.<List<String>>line(body, 1100, "messages"))
			.containsExactly("Die Rechnungsnr 1100 ist bereits vergeben.");

		confirm(JsonPath.read(body, "$.id")).andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM invoice WHERE source = 'CLUBDESK'")).isZero();
	}

	/** Spec "Ehemaliges Mitglied". */
	@Test
	void formerMemberIsImportedWithoutMember() throws Exception {
		withMember(ClubdeskInvoiceCsvFixture.ID_JACKET, "Ana", "Muster");
		String body = upload(ClubdeskInvoiceCsvFixture.csv(), null).andReturn().getResponse().getContentAsString();
		assertThat(this.<Boolean>line(body, 1208, "noMember")).isTrue();
		assertThat(this.<Boolean>line(body, 1200, "noMember")).isFalse();
		assertThat(this.<String>line(body, 1200, "memberName")).isEqualTo("Muster Ana");
		assertThat((Integer) JsonPath.read(body, "$.noMember")).isEqualTo(ClubdeskInvoiceCsvFixture.NEW - 1);

		confirm(JsonPath.read(body, "$.id")).andExpect(status().isOk());
		String former = invoiceId(1208);
		invoiceJson(former).andExpect(jsonPath("$.noMember").value(true))
			.andExpect(jsonPath("$.source").value("CLUBDESK"))
			.andExpect(jsonPath("$.externalId").value(ClubdeskInvoiceCsvFixture.ID_UNKNOWN))
			.andExpect(jsonPath("$.recipient.name").value("Alt Vera"))
			.andExpect(jsonPath("$.recipient.memberId").doesNotExist());
		String list = mvc.perform(as(get("/api/invoices"), treasurer, club)).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<List<Boolean>>read(list, "$[?(@.number == 1208)].noMember")).containsExactly(true);
		assertThat(JsonPath.<List<Boolean>>read(list, "$[?(@.number == 1200)].noMember")).containsExactly(false);
		assertThat(JsonPath.<List<String>>read(list, "$[?(@.number == 1200)].source")).containsExactly("CLUBDESK");
	}

	/** Spec "Gleiche Clubdesk-ID in anderem Verein". */
	@Test
	void memberOfAnotherClubIsNotMatched() throws Exception {
		UUID other = createClub("anderer-verein");
		superuser().sql("INSERT INTO member (club_id, number, last_name, external_id) VALUES (?, 1, 'Fremd', ?)")
			.params(other, ClubdeskInvoiceCsvFixture.ID_JACKET).update();

		String body = upload(ClubdeskInvoiceCsvFixture.csv(), null).andReturn().getResponse().getContentAsString();
		assertThat(this.<Boolean>line(body, 1200, "noMember")).isTrue();
		confirm(JsonPath.read(body, "$.id")).andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM invoice WHERE recipient_member_id IS NOT NULL")).isZero();
		assertThat(count("SELECT count(*) FROM invoice_member")).isZero();
	}

	/** Task 3.3, spec "Konto ohne QR-IBAN". */
	@Test
	void qrReferencesNeedAQrIban() throws Exception {
		upload(ClubdeskInvoiceCsvFixture.csv(), twintAccount).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("QR_IBAN_REQUIRED"))
			.andExpect(jsonPath("$.errors.accountId")
				.value("Die Datei enthält QR-Referenzen. Bitte ein Konto mit QR-IBAN wählen."));
		assertThat(count("SELECT count(*) FROM invoice_import")).isZero();
	}

	/** Task 3.3, spec "Falsche Prüfziffer": the row is not imported. */
	@Test
	void wrongCheckDigitIsNotImported() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM invoice WHERE number = 1209")).isZero();
	}

	// ---------------------------------------------------------------- 4.2 confirm

	/** Spec "Bestätigen", "Nummern fortführen" and the protocol. */
	@Test
	void confirmCreatesExactlyThePreviewedInvoices() throws Exception {
		BigDecimal openBefore = openTotal();
		String id = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		confirm(id).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("DONE"))
			.andExpect(jsonPath("$.newCount").value(ClubdeskInvoiceCsvFixture.NEW))
			.andExpect(jsonPath("$.userEmail").value("kassier@example.ch"))
			.andExpect(jsonPath("$.fileName").value("rechnungen.csv"));

		assertThat(count("SELECT count(*) FROM invoice WHERE source = 'CLUBDESK' AND import_id = '" + id + "'"))
			.isEqualTo(ClubdeskInvoiceCsvFixture.NEW);
		assertThat(openTotal().subtract(openBefore)).isEqualByComparingTo(ClubdeskInvoiceCsvFixture.OPEN_TOTAL);
		assertThat(count("SELECT count(*) FROM invoice_import WHERE content IS NOT NULL")).isZero();
		assertThat(count("SELECT count(*) FROM audit_event WHERE action = 'INVOICE_IMPORT'")).isEqualTo(1);
		mvc.perform(as(get("/api/club/invoice-number"), admin, club))
			.andExpect(jsonPath("$.nextNumber").value(ClubdeskInvoiceCsvFixture.HIGHEST_NUMBER + 1));
		mvc.perform(as(get("/api/invoice-imports"), treasurer, club)).andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].openTotal").value(2390.00));

		// Number, reference, dates, line and snapshot.
		String jacket = invoiceId(1200);
		invoiceJson(jacket).andExpect(jsonPath("$.status").value("ISSUED"))
			.andExpect(jsonPath("$.title").value("Trainerjacke"))
			.andExpect(jsonPath("$.reference").value(ClubdeskInvoiceCsvFixture.reference(1200)))
			.andExpect(jsonPath("$.invoiceDate").value("2026-06-01"))
			.andExpect(jsonPath("$.dueDate").value("2026-06-30"))
			.andExpect(jsonPath("$.total").value(85.00))
			.andExpect(jsonPath("$.lines.length()").value(1))
			.andExpect(jsonPath("$.lines[0].description").value("Trainerjacke"))
			.andExpect(jsonPath("$.lines[0].kind").value("IMPORTED"))
			.andExpect(jsonPath("$.deliveryStatus").value("NONE"))
			.andExpect(jsonPath("$.snapshot.accountIban").value(FixtureFiles.CLUB_QR_IBAN))
			.andExpect(jsonPath("$.snapshot.accountHolderName").value("Kassier Muster"))
			.andExpect(jsonPath("$.snapshot.clubName").value("KUD Folklore"));
		invoiceJson(invoiceId(1207)).andExpect(jsonPath("$.recipient.postalCode").value("4500"));
		invoiceJson(invoiceId(1206)).andExpect(jsonPath("$.recipient.country").doesNotExist());

		// The next invoice of ClubNesh continues after the highest imported number.
		String m = member("Neu", "Nach", 1990, "Weg 9", "neu@example.ch");
		String own = id(send(treasurer, post("/api/invoices"), """
				{"memberId":"%s","title":"Clanarina 2027","invoiceDate":"2026-12-18","dueDate":"2027-01-31",
				 "lines":[{"description":"Beitrag","quantity":1,"unitPrice":100}]}""".formatted(m)));
		send(treasurer, post("/api/invoices/" + own + "/issue"), "").andExpect(jsonPath("$.number").value(1282));
	}

	/** Spec "Offene Rechnung", "Teilweise bezahlt", "Bezahlt", storno and "Sponsor". */
	@Test
	void statusAndAmountsAreTakenOver() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		String openItems = mvc.perform(as(get("/api/open-items"), treasurer, club)).andReturn().getResponse()
			.getContentAsString();
		List<Integer> openNumbers = JsonPath.read(openItems, "$.items[*].number");
		assertThat(openNumbers).contains(1200, 1201, 1205).doesNotContain(1202, 1203);

		invoiceJson(invoiceId(1201)).andExpect(jsonPath("$.paid").value(80.00))
			.andExpect(jsonPath("$.openAmount").value(120.00));
		String partialPayments = mvc.perform(as(get("/api/payments").param("invoiceId", invoiceId(1201)), treasurer,
				club)).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(partialPayments, "$[*].source")).containsExactly("CLUBDESK_IMPORT");
		assertThat(JsonPath.<List<String>>read(partialPayments, "$[*].message")).containsExactly("Zahlung aus Clubdesk");
		assertThat(JsonPath.<List<Double>>read(partialPayments, "$[*].amount")).containsExactly(80.0);

		invoiceJson(invoiceId(1202)).andExpect(jsonPath("$.state").value("PAID"))
			.andExpect(jsonPath("$.paid").value(360.00));
		invoiceJson(invoiceId(1203)).andExpect(jsonPath("$.status").value("CANCELLED"))
			.andExpect(jsonPath("$.cancelReason").value("Storniert in Clubdesk"));
		invoiceJson(invoiceId(1205)).andExpect(jsonPath("$.recipient.name").value("Beispiel Bau AG"))
			.andExpect(jsonPath("$.total").value(1600.00));

		// Takeover payments: never "zu prüfen", hidden in the payment list, shown with the filter "aus Clubdesk".
		assertThat(count("SELECT count(*) FROM payment WHERE source = 'CLUBDESK_IMPORT'")).isEqualTo(2);
		assertThat(JsonPath.<List<Object>>read(payments(Map.of("review", "true")), "$")).isEmpty();
		assertThat(JsonPath.<List<Object>>read(payments(Map.of()), "$")).isEmpty();
		assertThat(JsonPath.<List<String>>read(payments(Map.of("clubdesk", "true")), "$[*].source"))
			.containsExactly("CLUBDESK_IMPORT", "CLUBDESK_IMPORT");
	}

	/** Spec "Mitglied vorhanden": the member counts as billed for this title. */
	@Test
	void matchedMemberIsBilledForTheTitle() throws Exception {
		String ana = withMember(ClubdeskInvoiceCsvFixture.ID_JACKET, "Ana", "Muster");
		join(prvi, ana, null);
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());

		String jacket = invoiceId(1200);
		invoiceJson(jacket).andExpect(jsonPath("$.recipient.memberId").value(ana))
			.andExpect(jsonPath("$.memberIds[0]").value(ana))
			.andExpect(jsonPath("$.noMember").value(false));
		String run = createRun("Trainerjacke", prvi);
		assertThat((Integer) JsonPath.read(run, "$.skippedMembers")).isEqualTo(1);
		assertThat((Integer) JsonPath.read(run, "$.created")).isZero();
	}

	/** Spec "Gleiche Datei zweimal". */
	@Test
	void sameFileTwiceCreatesNothingNew() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		long invoices = count("SELECT count(*) FROM invoice");
		long payments = count("SELECT count(*) FROM payment");

		String second = upload(ClubdeskInvoiceCsvFixture.csv(), null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.newCount").value(0))
			.andExpect(jsonPath("$.alreadyImported").value(ClubdeskInvoiceCsvFixture.NEW))
			.andExpect(jsonPath("$.openTotal").value(0))
			.andReturn().getResponse().getContentAsString();
		confirm(JsonPath.read(second, "$.id")).andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM invoice")).isEqualTo(invoices);
		assertThat(count("SELECT count(*) FROM payment")).isEqualTo(payments);
	}

	/** Design decision 5: a payment that came in before the import is allocated when the import is confirmed. */
	@Test
	void earlierPaymentIsAllocatedOnConfirm() throws Exception {
		camt(List.of(SyntheticCredit.qr(DAY, "85.00", ClubdeskInvoiceCsvFixture.reference(1200), "Muster Ana", "T-0")))
			.andExpect(jsonPath("$.reviewCount").value(1));
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		invoiceJson(invoiceId(1200)).andExpect(jsonPath("$.state").value("PAID"));
		assertThat(JsonPath.<List<Object>>read(payments(Map.of("review", "true")), "$")).isEmpty();
	}

	// ---------------------------------------------------------------- 4.3 undo, discard, cleanup

	/** Spec "Falsches Konto gewählt". */
	@Test
	void undoRemovesInvoicesAndTakeoverPayments() throws Exception {
		String id = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		confirm(id).andExpect(status().isOk());
		mvc.perform(as(post("/api/invoice-imports/" + id + "/undo"), treasurer, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("UNDONE"))
			.andExpect(jsonPath("$.undoneAt").exists());
		assertThat(count("SELECT count(*) FROM invoice")).isZero();
		assertThat(count("SELECT count(*) FROM payment")).isZero();
		assertThat(count("SELECT count(*) FROM audit_event WHERE action = 'INVOICE_IMPORT_UNDONE'")).isEqualTo(1);
		// The counter is not lowered.
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1282));
		// The protocol keeps the import; the file can be imported again.
		mvc.perform(as(get("/api/invoice-imports"), treasurer, club)).andExpect(jsonPath("$[0].status").value("UNDONE"));
		upload(ClubdeskInvoiceCsvFixture.csv(), null).andExpect(jsonPath("$.newCount").value(ClubdeskInvoiceCsvFixture.NEW));
		mvc.perform(as(post("/api/invoice-imports/" + id + "/undo"), treasurer, club)).andExpect(status().isConflict());
	}

	/** Spec "Zahlung schon zugeordnet" and design decision 6 (reminder sent). */
	@Test
	void undoIsRefusedOnceABankPaymentOrReminderExists() throws Exception {
		String id = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		confirm(id).andExpect(status().isOk());
		camt(List.of(SyntheticCredit.qr(DAY, "85.00", ClubdeskInvoiceCsvFixture.reference(1200), "Muster Ana", "T-1")));
		send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + invoiceId(1206) + "\"]}")
			.andExpect(status().isOk());

		mvc.perform(as(post("/api/invoice-imports/" + id + "/undo"), treasurer, club)).andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("UNDO_BLOCKED"))
			.andExpect(jsonPath("$.invoiceNumbers", Matchers.contains(1200, 1206)))
			.andExpect(jsonPath("$.detail", Matchers.containsString("1200, 1206")));
		assertThat(count("SELECT count(*) FROM invoice WHERE source = 'CLUBDESK'"))
			.isEqualTo(ClubdeskInvoiceCsvFixture.NEW);
	}

	/** Spec "Abbrechen". */
	@Test
	void discardWritesNothing() throws Exception {
		String id = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		mvc.perform(as(delete("/api/invoice-imports/" + id), treasurer, club)).andExpect(status().isNoContent());
		assertThat(count("SELECT count(*) FROM invoice")).isZero();
		assertThat(count("SELECT count(*) FROM invoice_import")).isZero();
		confirm(id).andExpect(status().isNotFound());
	}

	/** The uploaded file is removed after 24 hours. */
	@Test
	void cleanupJobRemovesOldFiles() throws Exception {
		String old = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		clock.set(Instant.parse("2026-12-19T08:00:00Z"));
		String fresh = importId(upload(ClubdeskInvoiceCsvFixture.csv(), null));
		clock.set(Instant.parse("2026-12-19T10:00:00Z"));

		cleanupJob.run();

		assertThat(count("SELECT count(*) FROM invoice_import WHERE content IS NULL AND id = '" + old + "'"))
			.isEqualTo(1);
		assertThat(count("SELECT count(*) FROM invoice_import WHERE content IS NOT NULL AND id = '" + fresh + "'"))
			.isEqualTo(1);
		treasurer = login("kassier@example.ch");
		confirm(old).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPIRED"));
	}

	// ---------------------------------------------------------------- 4.4 API

	/** Spec "Trainer ohne Berechtigung". */
	@Test
	void trainerIsForbidden() throws Exception {
		createUser("trainer@example.ch", club, Role.TRAINER);
		String trainer = login("trainer@example.ch");
		mvc.perform(as(multipart("/api/invoice-imports").file(file(ClubdeskInvoiceCsvFixture.csv())), trainer, club))
			.andExpect(status().isForbidden());
		mvc.perform(as(get("/api/invoice-imports"), trainer, club)).andExpect(status().isForbidden());
		// The admin may import too.
		mvc.perform(as(multipart("/api/invoice-imports").file(file(ClubdeskInvoiceCsvFixture.csv())), admin, club))
			.andExpect(status().isCreated());
	}

	/** Spec "Pflichtspalten fehlen", "Mitgliederexport statt Rechnungsexport" and a wrong file type. */
	@Test
	void understandableErrors() throws Exception {
		upload(ClubdeskInvoiceCsvFixture.csv().replace("\"Referenznummer\"", "\"Ref\""), null)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.file")
				.value("Das ist kein Clubdesk-Rechnungsexport. Es fehlen die Spalten: Referenznummer."))
			.andExpect(jsonPath("$.missingColumns[0]").value("Referenznummer"));
		upload(ClubdeskCsvFixture.csv(), null).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.file")
				.value("Das ist der Mitgliederexport von Clubdesk, nicht der Rechnungsexport."));
		mvc.perform(as(multipart("/api/invoice-imports").file(new MockMultipartFile("file", "Rechnung.pdf",
				"application/pdf", "%PDF-1.7".getBytes(StandardCharsets.US_ASCII))), treasurer, club))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.file", Matchers.startsWith("Die Datei ist keine CSV-Datei.")));
	}

	// ---------------------------------------------------------------- 5.1 billing

	/** Spec "Erinnerung für Clubdesk-Rechnung". */
	@Test
	void reminderForImportedInvoice() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		String jacket = invoiceId(1200);
		String overdue = mvc.perform(as(get("/api/open-items").param("overdue", "true"), treasurer, club))
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<Integer>>read(overdue, "$.items[*].number")).contains(1200);

		send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + jacket + "\"]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.emailed").value(1));
		var mail = deliverMails().stream().filter(m -> m.subject().startsWith("Zahlungserinnerung")).toList();
		assertThat(mail).singleElement().satisfies(m -> {
			assertThat(m.subject()).contains("Rechnung 1200 Trainerjacke");
			assertThat(m.attachments()).containsExactly("Zahlungserinnerung-1200.pdf");
		});
		invoiceJson(jacket).andExpect(jsonPath("$.reminderLevel").value(1));
	}

	/** Spec "PDF einer importierten Rechnung". */
	@Test
	void pdfOfImportedInvoice() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		String jacket = invoiceId(1200);
		byte[] pdf = mvc.perform(as(get("/api/invoices/" + jacket + "/pdf"), treasurer, club))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
		String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
		assertThat(text).contains("1200", "Trainerjacke", "85.00", "Muster Ana", "Zahlteil");

		Bill bill = TenantContext.callAs(club, () -> tx.execute(s -> {
			var inv = invoiceService.get(UUID.fromString(jacket));
			return InvoicePdf.bill(inv, inv.snapshot(), inv.reference(), inv.total());
		}));
		Bill parsed = QRBill.decodeQrCodeText(decodeQr(bill));
		assertThat(parsed.getReference()).isEqualTo(ClubdeskInvoiceCsvFixture.reference(1200));
		assertThat(parsed.getAmount()).isEqualByComparingTo("85.00");
		assertThat(parsed.getUnstructuredMessage()).isEqualTo("Rechnungsnr: 1200 / Trainerjacke");
		assertThat(parsed.getAccount()).isEqualTo(FixtureFiles.CLUB_QR_IBAN);
	}

	/** Imported invoices are not sent again; cancel, manual payment and CSV export work. */
	@Test
	void importedInvoicesAreNotSentAgain() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		String jacket = invoiceId(1200);
		send(treasurer, post("/api/invoices/" + jacket + "/resend"), "{\"email\":\"neu@example.ch\"}")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("IMPORTED"));
		send(treasurer, post("/api/invoices/" + jacket + "/to-print"), "").andExpect(status().isConflict());
		assertThat(deliverMails()).isEmpty();
		invoiceJson(jacket).andExpect(jsonPath("$.deliveryStatus").value("NONE"));

		send(treasurer, post("/api/payments/manual"),
				"{\"invoiceId\":\"" + invoiceId(1206) + "\",\"amount\":85,\"bookingDate\":\"2026-12-18\"}")
			.andExpect(status().isCreated());
		invoiceJson(invoiceId(1206)).andExpect(jsonPath("$.state").value("PAID"));
		send(treasurer, post("/api/invoices/" + invoiceId(1281) + "/cancel"), "{\"reason\":\"Doppelt\"}")
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));

		String csv = mvc.perform(as(get("/api/invoices/export"), treasurer, club)).andReturn().getResponse()
			.getContentAsString(StandardCharsets.UTF_8);
		assertThat(csv.lines().findFirst().orElseThrow()).contains("Herkunft", "Ohne Mitglied");
		assertThat(csv).contains("Clubdesk");
	}

	// ---------------------------------------------------------------- 5.2 reconciliation

	/** Spec "Zahlung nach dem Wechsel". */
	@Test
	void paymentAfterTheSwitch() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		camt(List.of(SyntheticCredit.qr(DAY, "200.00", ClubdeskInvoiceCsvFixture.reference(1281), "Zuletzt Eva", "T-2")))
			.andExpect(jsonPath("$.assignedCount").value(1))
			.andExpect(jsonPath("$.reviewCount").value(0));
		invoiceJson(invoiceId(1281)).andExpect(jsonPath("$.state").value("PAID"));
		assertThat(JsonPath.<List<Object>>read(payments(Map.of("review", "true")), "$")).isEmpty();
	}

	/** Spec "Nicht importierte Clubdesk-Referenz"; undoing a payment import keeps the takeover payments. */
	@Test
	void unknownClubdeskReferenceAndPaymentImportUndo() throws Exception {
		confirm(importId(upload(ClubdeskInvoiceCsvFixture.csv(), null))).andExpect(status().isOk());
		String result = camt(List.of(SyntheticCredit.qr(DAY, "50.00", ClubdeskInvoiceCsvFixture.reference(1500), "X",
				"T-3")))
			.andExpect(jsonPath("$.reviewCount").value(1))
			.andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<List<String>>read(payments(Map.of("review", "true")), "$[*].reviewReason"))
			.containsExactly("FOREIGN_REFERENCE");

		mvc.perform(as(post("/api/payment-imports/" + JsonPath.read(result, "$.importId") + "/undo"), treasurer, club))
			.andExpect(status().isOk());
		assertThat(count("SELECT count(*) FROM payment WHERE source = 'CLUBDESK_IMPORT'")).isEqualTo(2);
		invoiceJson(invoiceId(1201)).andExpect(jsonPath("$.paid").value(80.00));
	}

	// ---------------------------------------------------------------- helpers

	private ResultActions upload(String csv, String accountId) throws Exception {
		var request = multipart("/api/invoice-imports").file(file(csv));
		if (accountId != null) {
			request.param("accountId", accountId);
		}
		return mvc.perform(as(request, treasurer, club));
	}

	private static MockMultipartFile file(String csv) {
		return new MockMultipartFile("file", "rechnungen.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));
	}

	private static String importId(ResultActions upload) throws Exception {
		return JsonPath.read(upload.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(),
				"$.id");
	}

	private ResultActions confirm(String id) throws Exception {
		return mvc.perform(as(post("/api/invoice-imports/" + id + "/confirm"), treasurer, club));
	}

	private ResultActions camt(List<SyntheticCredit> credits) throws Exception {
		return mvc.perform(as(multipart("/api/payments/import").file(new MockMultipartFile("file", "camt054.xml", null,
				CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN, credits).getBytes(StandardCharsets.UTF_8)))
			.param("format", "CAMT"), treasurer, club)).andExpect(status().isCreated());
	}

	private String payments(Map<String, String> params) throws Exception {
		var request = get("/api/payments");
		params.forEach(request::param);
		return mvc.perform(as(request, treasurer, club)).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
	}

	private ResultActions invoiceJson(String id) throws Exception {
		return mvc.perform(as(get("/api/invoices/" + id), treasurer, club)).andExpect(status().isOk());
	}

	private BigDecimal openTotal() throws Exception {
		Number total = JsonPath.read(mvc.perform(as(get("/api/open-items"), treasurer, club)).andReturn().getResponse()
			.getContentAsString(), "$.totalOpen");
		return new BigDecimal(total.toString());
	}

	/** A member with the given Clubdesk ID, as the member import creates it. */
	private String withMember(String clubdeskId, String first, String last) throws Exception {
		String id = member(first, last, 1990, "Dorfstrasse 1", first.toLowerCase() + "@example.ch");
		superuser().sql("UPDATE member SET external_id = ? WHERE id = ?::uuid").params(clubdeskId, id).update();
		return id;
	}

	private String invoiceId(long number) {
		return superuser().sql("SELECT id::text FROM invoice WHERE club_id = ? AND number = ?").params(club, number)
			.query(String.class).single();
	}

	private long count(String sql) {
		String scoped = sql.contains("WHERE") ? sql.replaceFirst("WHERE", "WHERE club_id = ? AND")
				: sql + " WHERE club_id = ?";
		return superuser().sql(scoped).param(club).query(Long.class).single();
	}

	/** A field of the preview line of an invoice number. */
	private <T> T line(String preview, long number, String field) {
		List<T> values = JsonPath.read(preview, "$.lines[?(@.number == " + number + ")]." + field);
		assertThat(values).hasSize(1);
		return values.getFirst();
	}

	private static String decodeQr(Bill bill) throws Exception {
		bill.getFormat().setOutputSize(OutputSize.QR_CODE_WITH_QUIET_ZONE);
		bill.getFormat().setGraphicsFormat(GraphicsFormat.PNG);
		bill.getFormat().setResolution(300);
		BufferedImage image = ImageIO.read(new ByteArrayInputStream(QRBill.generate(bill)));
		var bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
		return new QRCodeReader().decode(bitmap, Map.of(DecodeHintType.PURE_BARCODE, Boolean.FALSE,
				DecodeHintType.TRY_HARDER, Boolean.TRUE)).getText();
	}

}
