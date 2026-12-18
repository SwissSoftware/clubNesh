package ch.clubnesh.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.fixtures.CamtFixture;
import ch.clubnesh.fixtures.CamtFixture.Message;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.fixtures.PaymentCsvFixtures;
import ch.clubnesh.fixtures.SyntheticCredit;

/** Tasks 9.2 to 9.5: the four adapters on synthetic files. */
class PaymentParsersTest {

	private static final LocalDate DAY = LocalDate.of(2027, 2, 10);

	private static final List<SyntheticCredit> CREDITS = List.of(
			SyntheticCredit.qr(DAY, "200.00", FixtureFiles.EXAMPLE_QR_REFERENCE, "Muster Ana", "QR-0001"),
			new SyntheticCredit(DAY, new BigDecimal("80.00"), null, "RF18539007547034", "Beispiel Mila", null, null,
					null, null, null, "Beitrag", "QR-0002"));

	@ParameterizedTest
	@ValueSource(ints = { 4, 5, 6, 7, 8 })
	void allCamtVersions(int version) {
		for (Message message : Message.values()) {
			String xml = CamtFixture.xml(message, version, FixtureFiles.CLUB_QR_IBAN, CREDITS,
					List.of(new CamtFixture.Debit(DAY, new BigDecimal("4.50"), "Gebühr", "DBIT-1")));

			List<ParsedCredit> credits = CamtParser.parse(xml.getBytes(StandardCharsets.UTF_8));

			assertThat(credits).hasSize(2).allSatisfy(c -> {
				assertThat(c.iban()).isEqualTo(FixtureFiles.CLUB_QR_IBAN);
				assertThat(c.bookingDate()).isEqualTo(DAY);
			});
			ParsedCredit qr = credits.getFirst();
			assertThat(qr.amount()).isEqualByComparingTo("200.00");
			assertThat(qr.reference()).isEqualTo(FixtureFiles.EXAMPLE_QR_REFERENCE);
			assertThat(qr.payerName()).isEqualTo("Muster Ana");
			assertThat(qr.payerAddress()).isEqualTo("Hauptstrasse 5, 4500, Solothurn");
			assertThat(qr.externalId()).isEqualTo("QR-0001");
			ParsedCredit rf = credits.get(1);
			assertThat(rf.reference()).isEqualTo("RF18539007547034");
			assertThat(rf.message()).isEqualTo("Beitrag");
		}
	}

	@Test
	void camtInZip() {
		String xml = CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN, CREDITS);
		assertThat(CamtParser.parse(CamtFixture.zip("auszug.xml", xml))).hasSize(2);
	}

	@Test
	void collectivePayoutIsRecognized() {
		String xml = CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN,
				List.of(SyntheticCredit.raiseNowPayout(DAY, "480.00", "RN-PAYOUT-1")));
		assertThat(CamtParser.parse(xml.getBytes(StandardCharsets.UTF_8))).singleElement()
			.satisfies(c -> assertThat(c.collectivePayout()).isTrue());
	}

	@Test
	void invalidFile() {
		for (String content : new String[] { "kein XML", "<Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:pain.001.001.09\"/>",
				"<?xml version=\"1.0\"?><Document xmlns=\"urn:iso:std:iso:20022:tech:xsd:camt.054.001.08\"><Ntfctn>" }) {
			assertThatThrownBy(() -> CamtParser.parse(content.getBytes(StandardCharsets.UTF_8)))
				.isInstanceOf(ApiException.class)
				.hasMessageContaining("error.payment.invalidCamt");
		}
		assertThatThrownBy(() -> CamtParser.parse(CamtFixture.zip("liesmich.txt", "Hallo")))
			.hasMessageContaining("error.payment.invalidCamt");
	}

	@Test
	void bankCsvWithGuessedMapping() {
		byte[] csv = PaymentCsvFixtures.bankCsv(List.of(
				SyntheticCredit.twint(DAY, "80.00", "Muster", "Ana", "+41791001001", null),
				SyntheticCredit.qr(DAY, "1600.00", FixtureFiles.EXAMPLE_QR_REFERENCE, "Probst Jonas", null)))
			.getBytes(StandardCharsets.UTF_8);
		var mapping = CsvParsers.guess(CsvParsers.header(csv));
		assertThat(mapping.dateColumn()).isEqualTo("Buchungsdatum");
		assertThat(mapping.creditColumn()).isEqualTo("Gutschrift");
		assertThat(mapping.textColumn()).isEqualTo("Buchungstext");

		List<ParsedCredit> credits = CsvParsers.bank(csv, mapping);

		// The debit (bank fee) is not a credit.
		assertThat(credits).hasSize(2);
		assertThat(credits.getFirst()).satisfies(c -> {
			assertThat(c.payerName()).isEqualTo("MUSTER, ANA");
			assertThat(c.phone()).isEqualTo("+41791001001");
			assertThat(c.method()).isEqualTo("twint");
			assertThat(c.reference()).isNull();
		});
		assertThat(credits.get(1)).satisfies(c -> {
			// "1'600.00"
			assertThat(c.amount()).isEqualByComparingTo("1600.00");
			assertThat(c.reference()).isEqualTo(FixtureFiles.EXAMPLE_QR_REFERENCE);
		});
	}

	@Test
	void numbers() {
		assertThat(CsvParsers.number("1'600.00", ".", "'", 2)).isEqualByComparingTo("1600.00");
		assertThat(CsvParsers.number("1’600.50", ".", "'", 2)).isEqualByComparingTo("1600.50");
		assertThat(CsvParsers.number("1.600,00", ",", ".", 2)).isEqualByComparingTo("1600.00");
		assertThat(CsvParsers.number("-500,00", ",", ".", 2)).isEqualByComparingTo("-500.00");
		assertThatThrownBy(() -> CsvParsers.number("zwei", ".", "'", 7)).hasMessageContaining("error.payment.csv.amount");
	}

	@Test
	void referenceInFreeText() {
		assertThat(CsvParsers.reference("Zahlung 21 00000 00003 13947 14300 09017 danke"))
			.isEqualTo(FixtureFiles.EXAMPLE_QR_REFERENCE);
		// Wrong check digit.
		assertThat(CsvParsers.reference("210000000003139471430009018")).isNull();
		assertThat(CsvParsers.reference("Ref RF18 5390 0754 7034")).isNull();
		assertThat(CsvParsers.reference("Ref RF18539007547034")).isEqualTo("RF18539007547034");
	}

	@Test
	void raiseNow() {
		byte[] csv = PaymentCsvFixtures.raiseNowCsv(List.of(new SyntheticCredit(DAY, new BigDecimal("200.00"), null,
				null, "Ana Muster", null, null, null, "+41791001001", "ana@example.ch", null, "rn-1")))
			.getBytes(StandardCharsets.UTF_8);

		assertThat(CsvParsers.raiseNow(csv)).singleElement().satisfies(c -> {
			assertThat(c.amount()).isEqualByComparingTo("200.00");
			assertThat(c.payerName()).isEqualTo("Ana Muster");
			assertThat(c.phone()).isEqualTo("+41791001001");
			assertThat(c.email()).isEqualTo("ana@example.ch");
			assertThat(c.method()).isEqualTo("twint");
			assertThat(c.externalId()).isEqualTo("rn-1");
			assertThat(c.bookingDate()).isEqualTo(DAY);
		});
	}

	@Test
	void payPalOnlyCompletedChfCredits() {
		byte[] csv = PaymentCsvFixtures.payPalCsv(List.of(new SyntheticCredit(DAY, new BigDecimal("200.00"),
				new BigDecimal("6.20"), null, "Ana Muster", null, null, null, null, "ana@example.ch", null, "PP-1")))
			.getBytes(StandardCharsets.UTF_8);

		assertThat(CsvParsers.payPal(csv)).singleElement().satisfies(c -> {
			assertThat(c.amount()).isEqualByComparingTo("200.00");
			assertThat(c.fee()).isEqualByComparingTo("6.20");
			assertThat(c.email()).isEqualTo("ana@example.ch");
			assertThat(c.externalId()).isEqualTo("PP-1");
		});
	}

}
