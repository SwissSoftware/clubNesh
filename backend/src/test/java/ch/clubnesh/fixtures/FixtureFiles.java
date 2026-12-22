package ch.clubnesh.fixtures;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * Writes all synthetic input files into a directory, for manual tests in the app (tasks 4.9, 8.10, 9.10) and for
 * {@link FixtureGeneratorTest}. Run {@link #main} to write them to {@code target/fixtures}.
 */
public final class FixtureFiles {

	/** Club account (QR-IBAN) and TWINT account of the synthetic club; IBANs with valid check digits. */
	public static final String CLUB_QR_IBAN = "CH4431999123000889012";
	public static final String TWINT_IBAN = "CH9300762011623852957";

	/** Example QR reference from the SIX implementation guidelines (valid check digit). */
	public static final String EXAMPLE_QR_REFERENCE = "210000000003139471430009017";

	private FixtureFiles() {
	}

	public static void main(String[] args) throws IOException {
		Path dir = Path.of(args.length > 0 ? args[0] : "target/fixtures");
		writeAll(dir);
		System.out.println("Fixtures written to " + dir.toAbsolutePath());
	}

	/** Writes the Clubdesk member and invoice exports, camt.054 (XML and ZIP), bank CSV, RaiseNow CSV and PayPal CSV. */
	public static void writeAll(Path dir) throws IOException {
		Files.createDirectories(dir);
		Files.writeString(dir.resolve("clubdesk-export.csv"), ClubdeskCsvFixture.csv(), StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("clubdesk-rechnungen.csv"), ClubdeskInvoiceCsvFixture.csv(),
				StandardCharsets.UTF_8);
		String camt = CamtFixture.camt054(CLUB_QR_IBAN, sampleQrCredits());
		Files.writeString(dir.resolve("camt054.xml"), camt, StandardCharsets.UTF_8);
		Files.write(dir.resolve("camt054.zip"), CamtFixture.zip("camt054.xml", camt));
		Files.writeString(dir.resolve("bank.csv"), PaymentCsvFixtures.bankCsv(sampleTwintCredits()),
				StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("raisenow.csv"), PaymentCsvFixtures.raiseNowCsv(sampleRaiseNowCredits()),
				StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("paypal.csv"), PaymentCsvFixtures.payPalCsv(samplePayPalCredits()),
				StandardCharsets.UTF_8);
	}

	static List<SyntheticCredit> sampleQrCredits() {
		var date = LocalDate.of(2027, 2, 10);
		return List.of(SyntheticCredit.qr(date, "200.00", EXAMPLE_QR_REFERENCE, "Muster Ana", "QR-0001"),
				SyntheticCredit.qr(date, "1600.00", EXAMPLE_QR_REFERENCE, "Beispiel Marko", "QR-0002"),
				SyntheticCredit.raiseNowPayout(date.plusDays(5), "480.00", "RN-PAYOUT-1"));
	}

	static List<SyntheticCredit> sampleTwintCredits() {
		var date = LocalDate.of(2027, 2, 12);
		return List.of(SyntheticCredit.twint(date, "80.00", "Muster", "Ana", "+41791001001", null),
				SyntheticCredit.twint(date, "200.00", "Beispiel", "Mila", "+41791001002", null),
				SyntheticCredit.qr(date, "1600.00", EXAMPLE_QR_REFERENCE, "Probst Jonas", null));
	}

	static List<SyntheticCredit> sampleRaiseNowCredits() {
		var date = LocalDate.of(2027, 2, 3);
		return List.of(credit(date, "200.00", null, "Ana Muster", "+41791001001", "rn-1"),
				credit(date, "200.00", null, "Mila Beispiel", "+41791001002", "rn-2"),
				credit(date, "80.00", null, "Jonas Probst", "+41791001003", "rn-3"));
	}

	static List<SyntheticCredit> samplePayPalCredits() {
		return List.of(credit(LocalDate.of(2027, 2, 6), "200.00", "6.20", "Ana Muster", null, "PP-1"));
	}

	private static SyntheticCredit credit(LocalDate date, String amount, String fee, String name, String phone,
			String id) {
		return new SyntheticCredit(date, new BigDecimal(amount), fee == null ? null : new BigDecimal(fee), null, name,
				null, null, null, phone, name.toLowerCase().replace(' ', '.') + "@example.ch", null, id);
	}

}
