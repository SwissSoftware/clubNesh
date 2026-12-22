package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ch.clubnesh.billing.InvoiceImportParser.Row;
import ch.clubnesh.billing.InvoiceImportParser.Target;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.CsvReader;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.ClubdeskInvoiceCsvFixture;

/**
 * Tasks 3.2 and 3.3 (spec invoice-import): reading the Clubdesk invoice export in every encoding and with both
 * separators, the values of a row, the status mapping and the reference check.
 */
class ClubdeskInvoiceCsvParserTest {

	private final ClubdeskInvoiceCsvParser parser = new ClubdeskInvoiceCsvParser();

	static Stream<Arguments> variants() {
		return Stream.of(Arguments.of("UTF-8", ','), Arguments.of("UTF-8", ';'), Arguments.of("UTF-8-BOM", ','),
				Arguments.of("UTF-8-BOM", ';'), Arguments.of("windows-1252", ','), Arguments.of("windows-1252", ';'));
	}

	static byte[] encode(String csv, String encoding) {
		if (encoding.equals("UTF-8-BOM")) {
			var out = new ByteArrayOutputStream();
			out.writeBytes(new byte[] { (byte) 0xEF, (byte) 0xBB, (byte) 0xBF });
			out.writeBytes(csv.getBytes(StandardCharsets.UTF_8));
			return out.toByteArray();
		}
		return csv.getBytes(Charset.forName(encoding));
	}

	private Map<Long, Row> parse(String encoding, char separator) {
		var result = parser.parse(encode(ClubdeskInvoiceCsvFixture.csv(ClubdeskInvoiceCsvFixture.invoices(), separator),
				encoding));
		assertThat(result.separator()).isEqualTo(String.valueOf(separator));
		assertThat(result.charset()).isEqualTo(encoding.startsWith("UTF-8") ? "UTF-8" : CsvReader.WINDOWS_1252.name());
		return result.rows().stream().collect(Collectors.toMap(Row::number, Function.identity()));
	}

	// ---------------------------------------------------------------- "Clubdesk-Rechnungsexport einlesen"

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void validFile(String encoding, char separator) {
		Map<Long, Row> rows = parse(encoding, separator);
		assertThat(rows).hasSize(ClubdeskInvoiceCsvFixture.ROWS);
		// The first Status column is the invoice status, the second (member status) is ignored.
		assertThat(rows.get(1208L).sourceStatus()).isEqualTo("Gestellt");
		assertThat(rows.get(1205L).recipient().name()).isEqualTo("Beispiel Bau AG");
		// Umlauts survive every encoding.
		assertThat(rows.get(1201L).title()).isEqualTo("Mitgliederbeitrag 2026");
	}

	@Test
	void missingColumnsAreNamed() {
		String csv = ClubdeskInvoiceCsvFixture.csv().replace("\"Referenznummer\"", "\"Referenz\"")
			.replace("\"Nummer\"", "\"Nr\"");
		assertThatThrownBy(() -> parser.parse(csv.getBytes(StandardCharsets.UTF_8)))
			.isInstanceOfSatisfying(ApiException.class, e -> {
				assertThat(e.fieldErrors().get("file").key()).isEqualTo("error.invoiceImport.missingColumns");
				assertThat(e.fieldErrors().get("file").args()).containsExactly("Nummer, Referenznummer");
				assertThat(e.properties().get("missingColumns")).isEqualTo(List.of("Nummer", "Referenznummer"));
			});
	}

	@Test
	void memberExportIsRecognized() {
		assertThatThrownBy(() -> parser.parse(ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8)))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors().get("file").key())
				.isEqualTo("error.invoiceImport.memberExport"));
	}

	@Test
	void binaryFileIsRejected() {
		assertThatThrownBy(() -> parser.parse("%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII)))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors().get("file").key())
				.isEqualTo("error.invoiceImport.fileType"));
		assertThatThrownBy(() -> parser.parse(new byte[] { 'P', 'K', 3, 4, 0, 0 }))
			.isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.fieldErrors().get("file").key())
				.isEqualTo("error.invoiceImport.fileType"));
	}

	// ---------------------------------------------------------------- "Werte der Rechnungszeile übernehmen"

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void trainerJacket(String encoding, char separator) {
		Row row = parse(encoding, separator).get(1200L);
		assertThat(row.valid()).isTrue();
		assertThat(row.title()).isEqualTo("Trainerjacke");
		assertThat(row.amount()).isEqualByComparingTo("85.00");
		assertThat(row.dueDate()).isEqualTo(LocalDate.of(2026, 6, 30));
		assertThat(row.invoiceDate()).isEqualTo(LocalDate.of(2026, 6, 1));
		assertThat(row.reference()).isEqualTo(ClubdeskInvoiceCsvFixture.reference(1200));
		assertThat(row.externalId()).isEqualTo(ClubdeskInvoiceCsvFixture.ID_JACKET);
		assertThat(row.recipient().name()).isEqualTo("Muster Ana");
		assertThat(row.recipient().salutation()).isEqualTo("Frau");
		assertThat(row.recipient().country()).isEqualTo("Schweiz");
		assertThat(row.recipient().shipping()).isEqualTo("EMAIL");
		assertThat(row.reminderLevel()).isZero();
		assertThat(row.paidDate()).isEqualTo(LocalDate.of(2026, 3, 16));
	}

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void amountWithThousandsSeparatorAndSponsor(String encoding, char separator) {
		Row row = parse(encoding, separator).get(1205L);
		assertThat(row.valid()).isTrue();
		assertThat(row.amount()).isEqualByComparingTo(new BigDecimal("1600.00"));
		assertThat(row.openAmount()).isEqualByComparingTo("1600.00");
		// Sponsor: company without first name.
		assertThat(row.recipient().name()).isEqualTo("Beispiel Bau AG");
	}

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void postalCodeTrimmedAndCountryOptional(String encoding, char separator) {
		Map<Long, Row> rows = parse(encoding, separator);
		assertThat(rows.get(1207L).recipient().postalCode()).isEqualTo("4500");
		assertThat(rows.get(1206L).recipient().country()).isNull();
		assertThat(rows.get(1206L).valid()).isTrue();
	}

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void invalidRow(String encoding, char separator) {
		var invoices = List.of(
				ClubdeskInvoiceCsvFixture.person("1300", "A", "85.00", "Gestellt", "85.00", "X", "Y", "1")
					.withDates("32.01.2026", "15.04.2026"),
				ClubdeskInvoiceCsvFixture.person("1301", "B", "", "Gestellt", "", "X", "Y", "2"),
				ClubdeskInvoiceCsvFixture.person("1302", "C", "85.00", "Gestellt", "85.00", "X", "Y", "3")
					.withNumber(""),
				ClubdeskInvoiceCsvFixture.person("1303", "D", "85.00", "Gestellt", "85.00", "X", "Y", "4")
					.withDates("2026-03-15", "15.04.2026"));
		var rows = parser.parse(encode(ClubdeskInvoiceCsvFixture.csv(invoices, separator), encoding)).rows();
		assertThat(rows).hasSize(4).noneMatch(Row::valid);
		assertThat(keys(rows.get(0))).containsExactly("error.invoiceImport.invoiceDate");
		assertThat(keys(rows.get(1))).containsExactly("error.invoiceImport.amount");
		assertThat(keys(rows.get(2))).containsExactly("error.invoiceImport.number");
		assertThat(keys(rows.get(3))).containsExactly("error.invoiceImport.invoiceDate");
	}

	// ---------------------------------------------------------------- "Rechnungsstatus übernehmen"

	@ParameterizedTest(name = "{0} {1}")
	@MethodSource("variants")
	void statusMapping(String encoding, char separator) {
		Map<Long, Row> rows = parse(encoding, separator);
		assertThat(rows.get(1200L).target()).isEqualTo(Target.OPEN);
		assertThat(rows.get(1200L).paid()).isEqualByComparingTo("0");

		Row partial = rows.get(1201L);
		assertThat(partial.target()).isEqualTo(Target.OPEN);
		assertThat(partial.openAmount()).isEqualByComparingTo("120.00");
		assertThat(partial.paid()).isEqualByComparingTo("80.00");

		// "Bezahlt" without open amount: fully paid.
		Row paid = rows.get(1202L);
		assertThat(paid.target()).isEqualTo(Target.PAID);
		assertThat(paid.openAmount()).isEqualByComparingTo("0");
		assertThat(paid.paid()).isEqualByComparingTo("360.00");

		assertThat(rows.get(1203L).target()).isEqualTo(Target.CANCELLED);

		Row draft = rows.get(1204L);
		assertThat(draft.target()).isEqualTo(Target.SKIPPED);
		assertThat(draft.sourceStatus()).isEqualTo("Entwurf");
		assertThat(draft.valid()).isTrue();
	}

	@Test
	void unknownStatusIsSkipped() {
		var rows = parser.parse(ClubdeskInvoiceCsvFixture.csv(List.of(ClubdeskInvoiceCsvFixture
			.person("1300", "A", "85.00", "Irgendwas", "85.00", "X", "Y", "1"))).getBytes(StandardCharsets.UTF_8)).rows();
		assertThat(rows.getFirst().target()).isEqualTo(Target.SKIPPED);
		assertThat(rows.getFirst().sourceStatus()).isEqualTo("Irgendwas");
	}

	@Test
	void reminderLevel() {
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("")).isZero();
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("1. Mahnung")).isEqualTo(1);
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("2. Mahnung")).isEqualTo(2);
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("Mahnstufe 2")).isEqualTo(2);
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("Gemahnt")).isEqualTo(1);
		assertThat(ClubdeskInvoiceCsvParser.reminderLevel("3. Mahnung")).isEqualTo(1);

		var rows = parser.parse(ClubdeskInvoiceCsvFixture.csv(List.of(ClubdeskInvoiceCsvFixture
			.person("1300", "A", "85.00", "Gestellt", "85.00", "X", "Y", "1").withDunning("2. Mahnung")))
			.getBytes(StandardCharsets.UTF_8)).rows();
		assertThat(rows.getFirst().reminderLevel()).isEqualTo(2);
	}

	@Test
	void openAmountAboveAmountIsAnError() {
		var rows = parser.parse(ClubdeskInvoiceCsvFixture.csv(List.of(ClubdeskInvoiceCsvFixture
			.person("1300", "A", "85.00", "Gestellt", "90.00", "X", "Y", "1"))).getBytes(StandardCharsets.UTF_8)).rows();
		assertThat(keys(rows.getFirst())).containsExactly("error.invoiceImport.openAmount");
	}

	// ---------------------------------------------------------------- task 3.3: references

	@Test
	void wrongCheckDigit() {
		Row row = parser.parse(ClubdeskInvoiceCsvFixture.csv().getBytes(StandardCharsets.UTF_8)).rows().stream()
			.filter(r -> r.number() == 1209L).findFirst().orElseThrow();
		assertThat(row.valid()).isFalse();
		assertThat(keys(row)).containsExactly("error.invoiceImport.referenceCheckDigit");
	}

	@Test
	void referenceFormats() {
		String qr = ClubdeskInvoiceCsvFixture.reference(1200);
		assertThat(ClubdeskInvoiceCsvParser.checkReference(qr)).isNull();
		assertThat(ClubdeskInvoiceCsvParser.checkReference(ClubdeskInvoiceCsvFixture.wrongCheckDigit(qr)))
			.isEqualTo("error.invoiceImport.referenceCheckDigit");
		assertThat(ClubdeskInvoiceCsvParser.checkReference(qr.substring(1)))
			.isEqualTo("error.invoiceImport.referenceFormat");
		assertThat(ClubdeskInvoiceCsvParser.checkReference(PaymentReferences.creditorReference(1200))).isNull();
		assertThat(ClubdeskInvoiceCsvParser.checkReference("RF001200"))
			.isEqualTo("error.invoiceImport.referenceCheckDigit");
		assertThat(ClubdeskInvoiceCsvParser.checkReference("ABC")).isEqualTo("error.invoiceImport.referenceFormat");
		assertThat(ClubdeskInvoiceCsvParser.checkReference("")).isEqualTo("error.invoiceImport.referenceMissing");
		// Blanks as printed on paper are removed.
		assertThat(ClubdeskInvoiceCsvParser.normalizeReference("21 00000 00003 13947 14300 09017"))
			.isEqualTo("210000000003139471430009017");
		assertThat(ClubdeskInvoiceCsvParser.isQrReference(qr)).isTrue();
		assertThat(ClubdeskInvoiceCsvParser.isQrReference(PaymentReferences.creditorReference(1200))).isFalse();
	}

	private static List<String> keys(Row row) {
		return row.errors().stream().map(ApiException.Text::key).toList();
	}

}
