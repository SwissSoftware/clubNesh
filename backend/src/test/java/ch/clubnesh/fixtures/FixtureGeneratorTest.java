package ch.clubnesh.fixtures;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Document;

/** Task 1.5: the generator writes all files, and their structure matches the real templates. */
class FixtureGeneratorTest {

	/** The real Clubdesk export, if present on this machine (never in the repository, design decision 14). */
	private static final Path REAL_CLUBDESK_EXPORT = Path.of("../openspec/inputDocs/export.csv");
	private static final Path REAL_INVOICE_EXPORT = Path.of("../openspec/inputDocs/exportClubDesk.csv");

	@TempDir
	Path dir;

	@Test
	void writesAllFiles() throws IOException {
		FixtureFiles.writeAll(dir);

		assertThat(dir.resolve("clubdesk-export.csv")).isNotEmptyFile();
		assertThat(firstLine(dir.resolve("clubdesk-rechnungen.csv"))).startsWith("\"Nummer\",\"Rechnungsdatum\"");
		assertThat(dir.resolve("camt054.xml")).isNotEmptyFile();
		assertThat(dir.resolve("camt054.zip")).isNotEmptyFile();
		assertThat(firstLine(dir.resolve("bank.csv"))).isEqualTo(String.join(";", PaymentCsvFixtures.BANK_HEADER));
		assertThat(firstLine(dir.resolve("raisenow.csv")))
			.isEqualTo(String.join(",", PaymentCsvFixtures.RAISENOW_HEADER));
		assertThat(firstLine(dir.resolve("paypal.csv"))).isEqualTo(String.join(",", PaymentCsvFixtures.PAYPAL_HEADER));
	}

	@Test
	void clubdeskHeaderMatchesTheRealExport() throws IOException {
		List<List<String>> rows = parseCsv(ClubdeskCsvFixture.csv(), ',');
		assertThat(rows.getFirst()).hasSize(45).isEqualTo(ClubdeskCsvFixture.HEADER);

		// Compared with the real file only where it exists locally; only its header line is read.
		assumeTrue(Files.exists(REAL_CLUBDESK_EXPORT), "real Clubdesk export not present");
		String realHeader = firstLine(REAL_CLUBDESK_EXPORT);
		assertThat(parseCsv(realHeader + "\n", ',').getFirst()).isEqualTo(ClubdeskCsvFixture.HEADER);
	}

	/**
	 * Column names of the real Clubdesk invoice export (only the names, no values; change import-clubdesk-invoices,
	 * task 3.1). {@code Status} occurs twice: invoice status, then member status.
	 */
	private static final List<String> REAL_INVOICE_EXPORT_COLUMNS = List.of("Nummer", "Rechnungsdatum", "Empfänger",
			"Betreff", "Betrag", "Status", "Mahnstatus", "Fällig am", "Nachname", "Vorname", "Firma", "Geburtsdatum",
			"Jahrgang", "Adresse", "Adress-Zusatz", "PLZ", "Ort", "Land", "Telefon Privat", "Telefon Geschäft",
			"Telefon Mobil", "Fax", "E-Mail", "E-Mail Alternativ", "Status", "Eintritt", "Geschlecht", "Zivilstand",
			"Nationalität", "Anrede", "Briefanrede", "Benutzer-Id", "Austritt", "Firmen-Webseite", "Nie mahnen", "IBAN",
			"BIC", "Kontoinhaber", "SEPA-Lastschrift erlauben", "Mandatsreferenz", "Mandat Unterschriftsdatum",
			"Lastschriftart", "Letzter Lastschrifteinzug", "Titel", "IBAN (maskiert)", "Abgeschlossen am",
			"Kommunikationsart", "[Letzte Änderung]", "[Geändert durch]", "Offener Betrag", "Überbezahlt Betrag",
			"Abgeschrieben Betrag", "Zahlungsart", "Referenznummer", "Versandart", "Erstellt am", "Geändert am",
			"[Id]");

	@Test
	void clubdeskInvoiceHeaderMatchesTheRealExport() throws IOException {
		String csv = ClubdeskInvoiceCsvFixture.csv();
		assertThat(csv).doesNotStartWith("\uFEFF").doesNotContain("\r\n");
		List<List<String>> rows = parseCsv(csv, ',');
		assertThat(rows.getFirst()).hasSize(58).isEqualTo(REAL_INVOICE_EXPORT_COLUMNS);
		assertThat(rows.getFirst().indexOf("Status")).isEqualTo(5);
		assertThat(rows.getFirst().lastIndexOf("Status")).isEqualTo(24);

		// The stored column list is checked against the real file only where it exists locally (header line only).
		assumeTrue(Files.exists(REAL_INVOICE_EXPORT), "real Clubdesk invoice export not present");
		String realHeader = firstLine(REAL_INVOICE_EXPORT);
		assertThat(parseCsv(realHeader + "\n", ',').getFirst()).isEqualTo(REAL_INVOICE_EXPORT_COLUMNS);
	}

	@Test
	void clubdeskInvoiceExportCoversEveryCase() {
		List<List<String>> rows = parseCsv(ClubdeskInvoiceCsvFixture.csv(), ',');
		List<String> header = rows.getFirst();
		List<List<String>> data = rows.subList(1, rows.size());
		assertThat(data).hasSize(ClubdeskInvoiceCsvFixture.ROWS).allSatisfy(r -> assertThat(r).hasSize(58));
		Function<String, Integer> col = header::indexOf;
		assertThat(data.stream().map(r -> r.get(5)))
			.contains("Gestellt", "Teilweise bezahlt", "Bezahlt", "Storniert", "Entwurf");
		// Company without first name, row without country, postal code with a blank, amount with thousands separator.
		assertThat(data).anyMatch(r -> !r.get(col.apply("Firma")).isEmpty() && r.get(col.apply("Vorname")).isEmpty());
		assertThat(data).anyMatch(r -> r.get(col.apply("Land")).isEmpty());
		assertThat(data).anyMatch(r -> r.get(col.apply("PLZ")).endsWith(" "));
		assertThat(data).anyMatch(r -> r.get(col.apply("Betrag")).equals("1'600.00"));
		assertThat(data).anyMatch(r -> r.get(col.apply("[Id]")).equals(ClubdeskInvoiceCsvFixture.ID_UNKNOWN));
		// All references are 27 digits with the test prefix; exactly one has a wrong check digit.
		List<String> references = data.stream().map(r -> r.get(col.apply("Referenznummer"))).toList();
		assertThat(references).allMatch(r -> r.matches("[0-9]{27}") && r.startsWith(ClubdeskInvoiceCsvFixture.PREFIX));
		assertThat(references.stream().filter(r -> mod10Recursive(r.substring(0, 26)) != r.charAt(26) - '0'))
			.hasSize(1);
		// Not ClubNesh references: the digit after the prefix is not the marker 7.
		assertThat(references).allMatch(r -> r.charAt(ClubdeskInvoiceCsvFixture.PREFIX.length()) != '7');
		assertThat(data.stream().map(r -> r.get(col.apply("Rechnungsdatum"))))
			.allMatch(d -> d.matches("\\d{2}\\.\\d{2}\\.\\d{4}"));
	}

	@Test
	void clubdeskExportHasTheStructureOfTheRealOne() {
		String csv = ClubdeskCsvFixture.csv();
		assertThat(csv).doesNotStartWith("\uFEFF").doesNotContain("\r\n").startsWith("\"Nachname\",\"Vorname\"");

		List<List<String>> rows = parseCsv(csv, ',');
		List<Map<String, String>> members = rows.subList(1, rows.size()).stream().map(r -> {
			assertThat(r).hasSize(45);
			Map<String, String> map = new HashMap<>();
			for (int i = 0; i < 45; i++) {
				map.put(ClubdeskCsvFixture.HEADER.get(i), r.get(i));
			}
			return map;
		}).toList();

		assertThat(members).hasSize(SyntheticClub.EXPECTED_ROWS);
		assertThat(count(members, m -> m.get("Status"))).containsEntry("Aktivmitglied", 138L)
			.containsEntry("Passivmitglied", 9L);
		assertThat(members.stream().filter(m -> m.get("Nachname").isEmpty() && m.get("Firma").isEmpty())).hasSize(1);
		assertThat(members.stream().filter(m -> !m.get("Firma").isEmpty())).hasSize(4);
		assertThat(members.stream().filter(m -> m.get("Geburtsdatum").isEmpty())).hasSize(14);
		assertThat(members.stream().map(m -> m.get("Geburtsdatum")).filter(d -> !d.isEmpty()))
			.allMatch(d -> d.matches("\\d{2}\\.\\d{2}\\.\\d{4}"));
		assertThat(members.stream().map(m -> m.get("Eintritt"))).allMatch(String::isEmpty);
		assertThat(members.stream().map(m -> m.get("[Id]"))).allMatch(id -> id.matches("\\d{7}")).doesNotHaveDuplicates();

		// Groups with functions in brackets, including functions with brackets like "Präsident(in)".
		assertThat(members.stream().map(m -> m.get("[Gruppen]")))
			.contains("Vorstand (Präsident(in)), 1. Ansambl (Umetnicki Rukovodilac), Rekreativni Ansambl")
			.anyMatch(g -> g.contains("Pripremni Ansambl (Umetnicki Rukovodilac), 1. Ansambl (Umetnicki Rukovodilac)"));
		Map<String, Long> groups = members.stream()
			.flatMap(m -> List.of(m.get("[Gruppen]").split(", (?![^(]*\\))")).stream())
			.filter(g -> !g.isEmpty())
			.map(g -> g.replaceFirst(" \\(.*\\)$", ""))
			.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
		assertThat(groups.keySet()).containsExactlyInAnyOrder(SyntheticClub.DECIJI, SyntheticClub.PRIPREMNI,
				SyntheticClub.PRVI, SyntheticClub.REKREATIVNI, SyntheticClub.PASIVNI, SyntheticClub.VORSTAND,
				SyntheticClub.SPONSOREN);
		assertThat(groups).containsEntry(SyntheticClub.PASIVNI, 9L)
			.containsEntry(SyntheticClub.VORSTAND, 7L)
			.containsEntry(SyntheticClub.SPONSOREN, 6L);
		assertThat(members.stream().filter(m -> m.get("[Gruppen]").contains("Umetnicki Rukovodilac"))).hasSize(7);

		// Remarks with "Schlüssel: Wert": Mama, Tata, Schuhgrösse and an unknown key.
		Set<String> keys = members.stream()
			.flatMap(m -> m.get("Bemerkungen").lines())
			.map(l -> l.replaceFirst(":.*", ""))
			.collect(Collectors.toSet());
		assertThat(keys).contains("Mama", "Tata", "Schuhgrösse", "Baba");

		// Households: 30 addresses with several members, 4 of them with mixed last names.
		Map<String, List<Map<String, String>>> byAddress = members.stream()
			.collect(Collectors.groupingBy(m -> normalizeStreet(m.get("Adresse")) + "|" + m.get("PLZ").trim()));
		var shared = byAddress.values().stream().filter(l -> l.size() > 1).toList();
		assertThat(shared).hasSize(30);
		assertThat(shared.stream().filter(l -> l.stream().map(m -> m.get("Nachname")).distinct().count() > 1))
			.hasSize(4);
	}

	@Test
	void datasetIsBuiltForTheExpectedFeeRun() {
		List<SyntheticMember> members = SyntheticClub.members();
		assertThat(members.stream().filter(m -> m.scenario().matches("P1-\\d+ adult"))
			.count()).isEqualTo(SyntheticClub.EXPECTED_FAMILY_PACKAGE_1);
		assertThat(members.stream().filter(m -> m.scenario().matches("P2-\\d+ adult"))
			.count()).isEqualTo(2L * SyntheticClub.EXPECTED_FAMILY_PACKAGE_2);
		assertThat(members.stream().filter(m -> m.scenario().equals("single child") || m.scenario().equals("sibling child"))
			.count()).isEqualTo(SyntheticClub.EXPECTED_SINGLE_CHILD_INVOICES);
		// Same data on every call.
		assertThat(SyntheticClub.members()).isEqualTo(members);
	}

	@Test
	void camtDocumentsAreWellFormedInAllVersions() throws Exception {
		for (CamtFixture.Message message : CamtFixture.Message.values()) {
			for (int version = 4; version <= 8; version++) {
				String xml = CamtFixture.xml(message, version, FixtureFiles.CLUB_QR_IBAN, FixtureFiles.sampleQrCredits(),
						List.of(new CamtFixture.Debit(java.time.LocalDate.of(2027, 2, 1), new java.math.BigDecimal("4.50"),
								"Gebühr", "D-1")));
				Document doc = parse(xml.getBytes(StandardCharsets.UTF_8));
				assertThat(doc.getDocumentElement().getNamespaceURI())
					.isEqualTo("urn:iso:std:iso:20022:tech:xsd:" + message.name + ".001.0" + version);
				assertThat(doc.getElementsByTagNameNS("*", "Ntry").getLength()).isEqualTo(4);
				assertThat(doc.getElementsByTagNameNS("*", "IBAN").item(0).getTextContent())
					.isEqualTo(FixtureFiles.CLUB_QR_IBAN);
			}
		}
		String camt = CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN, FixtureFiles.sampleQrCredits());
		assertThat(camt).contains("<Ref>" + FixtureFiles.EXAMPLE_QR_REFERENCE + "</Ref>", "RaiseNow Payout",
				"<CdtDbtInd>DBIT</CdtDbtInd>");
		try (var zip = new ZipInputStream(new ByteArrayInputStream(CamtFixture.zip("camt054.xml", camt)))) {
			assertThat(zip.getNextEntry().getName()).isEqualTo("camt054.xml");
			assertThat(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo(camt);
		}
	}

	@Test
	void paymentCsvsCarryTheFormatsTheParsersMustHandle() {
		String bank = PaymentCsvFixtures.bankCsv(FixtureFiles.sampleTwintCredits());
		assertThat(bank).contains("\"Gutschrift TWINT MUSTER, ANA;+41791001001\"", "1'600.00",
				"Referenz " + FixtureFiles.EXAMPLE_QR_REFERENCE);
		assertThat(PaymentCsvFixtures.swiss(new java.math.BigDecimal("1234567.5"))).isEqualTo("1'234'567.50");

		String paypal = PaymentCsvFixtures.payPalCsv(FixtureFiles.samplePayPalCredits());
		List<List<String>> rows = parseCsv(paypal, ',');
		assertThat(rows.get(1)).contains("Zahlungseingang", "Abgeschlossen", "CHF", "200,00", "-6,20", "193,80");
		assertThat(rows).hasSize(5);

		List<List<String>> raiseNow = parseCsv(PaymentCsvFixtures.raiseNowCsv(FixtureFiles.sampleRaiseNowCredits()), ',');
		assertThat(raiseNow).hasSize(5);
		assertThat(raiseNow.get(1)).contains("succeeded", "200.00", "twint", "+41791001001");
	}

	@Test
	void sampleIbansAndReferenceAreValid() {
		assertThat(ibanValid(FixtureFiles.CLUB_QR_IBAN)).isTrue();
		assertThat(ibanValid(FixtureFiles.TWINT_IBAN)).isTrue();
		// QR-IBAN: institution ID 30000-31999.
		assertThat(Integer.parseInt(FixtureFiles.CLUB_QR_IBAN.substring(4, 9))).isBetween(30000, 31999);
		assertThat(mod10Recursive(FixtureFiles.EXAMPLE_QR_REFERENCE.substring(0, 26)))
			.isEqualTo(FixtureFiles.EXAMPLE_QR_REFERENCE.charAt(26) - '0');
	}

	private static Map<String, Long> count(List<Map<String, String>> rows, Function<Map<String, String>, String> key) {
		return rows.stream().collect(Collectors.groupingBy(key, Collectors.counting()));
	}

	private static String normalizeStreet(String street) {
		return street.toLowerCase().replace("str.", "strasse").replaceAll("[^a-z0-9äöü]", "");
	}

	private static String firstLine(Path file) throws IOException {
		try (var lines = Files.lines(file, StandardCharsets.UTF_8)) {
			return lines.findFirst().orElseThrow().replace("\uFEFF", "");
		}
	}

	private static Document parse(byte[] xml) throws Exception {
		var factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
	}

	private static boolean ibanValid(String iban) {
		String rearranged = iban.substring(4) + iban.substring(0, 4);
		var digits = new StringBuilder();
		for (char c : rearranged.toCharArray()) {
			digits.append(Character.isDigit(c) ? String.valueOf(c) : String.valueOf(c - 'A' + 10));
		}
		return new BigInteger(digits.toString()).mod(BigInteger.valueOf(97)).intValue() == 1;
	}

	private static int mod10Recursive(String digits) {
		int[] table = { 0, 9, 4, 6, 8, 2, 7, 1, 3, 5 };
		int carry = 0;
		for (char c : digits.toCharArray()) {
			carry = table[(carry + c - '0') % 10];
		}
		return (10 - carry) % 10;
	}

	/** Minimal RFC 4180 reader: quoted fields may contain separators, quotes and line breaks. */
	static List<List<String>> parseCsv(String text, char separator) {
		var rows = new ArrayList<List<String>>();
		var row = new ArrayList<String>();
		var field = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (quoted) {
				if (c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"') {
					field.append('"');
					i++;
				}
				else if (c == '"') {
					quoted = false;
				}
				else {
					field.append(c);
				}
			}
			else if (c == '"') {
				quoted = true;
			}
			else if (c == separator) {
				row.add(field.toString());
				field.setLength(0);
			}
			else if (c == '\n' || c == '\r') {
				if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
					i++;
				}
				row.add(field.toString());
				field.setLength(0);
				rows.add(row);
				row = new ArrayList<>();
			}
			else {
				field.append(c);
			}
		}
		if (!field.isEmpty() || !row.isEmpty()) {
			row.add(field.toString());
			rows.add(row);
		}
		return rows;
	}

}
