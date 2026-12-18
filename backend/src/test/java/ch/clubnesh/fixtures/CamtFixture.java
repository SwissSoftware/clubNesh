package ch.clubnesh.fixtures;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes ISO 20022 camt.053 (statement) and camt.054 (notification) documents in the Swiss Payment Standards
 * structure, versions .001.04 to .001.08 (design decision 9). Credits are {@code CRDT}, debits {@code DBIT}.
 * <p>
 * Differences between versions that the parser must handle: from .001.08 the entry status is {@code <Sts><Cd>} and
 * the debtor is wrapped in {@code <Pty>}; before, both are flat.
 */
public final class CamtFixture {

	public enum Message {
		CAMT_053("camt.053", "BkToCstmrStmt", "Stmt"),
		CAMT_054("camt.054", "BkToCstmrDbtCdtNtfctn", "Ntfctn");

		final String name;
		final String root;
		final String report;

		Message(String name, String root, String report) {
			this.name = name;
			this.root = root;
			this.report = report;
		}
	}

	/** A debit (e.g. bank fee); the import must ignore it. */
	public record Debit(LocalDate bookingDate, BigDecimal amount, String text, String transactionId) {
	}

	private CamtFixture() {
	}

	/** camt.054.001.08 for {@code iban} with the given credits and one bank fee debit. */
	public static String camt054(String iban, List<SyntheticCredit> credits) {
		return xml(Message.CAMT_054, 8, iban, credits,
				List.of(new Debit(LocalDate.of(2027, 2, 28), new BigDecimal("4.50"), "Kontoführung", "DBIT-FEE-1")));
	}

	/**
	 * @param version minor version 4 to 8 ({@code camt.05x.001.0<version>})
	 */
	public static String xml(Message message, int version, String iban, List<SyntheticCredit> credits,
			List<Debit> debits) {
		if (version < 4 || version > 8) {
			throw new IllegalArgumentException("camt version .001.0" + version + " not supported");
		}
		String ns = "urn:iso:std:iso:20022:tech:xsd:" + message.name + ".001.0" + version;
		var sb = new StringBuilder();
		sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
		sb.append("<Document xmlns=\"").append(ns).append("\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">\n");
		sb.append(" <").append(message.root).append(">\n");
		sb.append("  <GrpHdr><MsgId>MSG-").append(iban.hashCode() & 0xffff).append("</MsgId>")
			.append("<CreDtTm>2027-03-01T06:00:00</CreDtTm></GrpHdr>\n");
		sb.append("  <").append(message.report).append(">\n");
		sb.append("   <Id>REP-1</Id><CreDtTm>2027-03-01T06:00:00</CreDtTm>\n");
		sb.append("   <Acct><Id><IBAN>").append(iban).append("</IBAN></Id><Ccy>CHF</Ccy></Acct>\n");
		if (message == Message.CAMT_053) {
			sb.append("   <Bal><Tp><CdOrPrtry><Cd>OPBD</Cd></CdOrPrtry></Tp><Amt Ccy=\"CHF\">1000.00</Amt>")
				.append("<CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2027-02-01</Dt></Dt></Bal>\n");
		}
		for (SyntheticCredit c : credits) {
			entry(sb, version, "CRDT", c.amount(), c.bookingDate(), c.transactionId(), c.reference(), c.payerName(),
					c.payerStreet(), c.payerPostalCode(), c.payerCity(), c.message());
		}
		for (Debit d : debits) {
			entry(sb, version, "DBIT", d.amount(), d.bookingDate(), d.transactionId(), null, null, null, null, null,
					d.text());
		}
		sb.append("  </").append(message.report).append(">\n");
		sb.append(" </").append(message.root).append(">\n");
		sb.append("</Document>\n");
		return sb.toString();
	}

	/** The document packed in a ZIP file, as some banks deliver it. */
	public static byte[] zip(String fileName, String xml) {
		var out = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(out)) {
			zip.putNextEntry(new ZipEntry(fileName));
			zip.write(xml.getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	private static void entry(StringBuilder sb, int version, String indicator, BigDecimal amount, LocalDate date,
			String transactionId, String reference, String party, String street, String postalCode, String city,
			String text) {
		String amt = "<Amt Ccy=\"CHF\">" + amount.setScale(2).toPlainString() + "</Amt>";
		sb.append("   <Ntry>\n");
		sb.append("    ").append(amt).append("<CdtDbtInd>").append(indicator).append("</CdtDbtInd>\n");
		sb.append("    ").append(version >= 8 ? "<Sts><Cd>BOOK</Cd></Sts>" : "<Sts>BOOK</Sts>").append('\n');
		sb.append("    <BookgDt><Dt>").append(date).append("</Dt></BookgDt><ValDt><Dt>").append(date)
			.append("</Dt></ValDt>\n");
		sb.append("    <AcctSvcrRef>").append(transactionId).append("</AcctSvcrRef>\n");
		sb.append("    <BkTxCd><Domn><Cd>PMNT</Cd><Fmly><Cd>RCDT</Cd><SubFmlyCd>")
			.append("CRDT".equals(indicator) ? "VCOM" : "CHRG")
			.append("</SubFmlyCd></Fmly></Domn></BkTxCd>\n");
		sb.append("    <NtryDtls><TxDtls>\n");
		sb.append("     <Refs><AcctSvcrRef>").append(transactionId).append("</AcctSvcrRef></Refs>\n");
		sb.append("     ").append(amt).append("<CdtDbtInd>").append(indicator).append("</CdtDbtInd>\n");
		if (party != null) {
			String name = "<Nm>" + escape(party) + "</Nm>";
			String address = street == null ? ""
					: "<PstlAdr><StrtNm>" + escape(street) + "</StrtNm><PstCd>" + postalCode + "</PstCd><TwnNm>"
							+ escape(city) + "</TwnNm><Ctry>CH</Ctry></PstlAdr>";
			sb.append("     <RltdPties><Dbtr>")
				.append(version >= 8 ? "<Pty>" + name + address + "</Pty>" : name + address)
				.append("</Dbtr></RltdPties>\n");
		}
		if (reference != null || text != null) {
			sb.append("     <RmtInf>");
			if (text != null) {
				sb.append("<Ustrd>").append(escape(text)).append("</Ustrd>");
			}
			if (reference != null) {
				String type = reference.startsWith("RF") ? "SCOR" : "QRR";
				String typeXml = type.equals("SCOR") ? "<Tp><CdOrPrtry><Cd>SCOR</Cd></CdOrPrtry></Tp>"
						: "<Tp><CdOrPrtry><Prtry>QRR</Prtry></CdOrPrtry></Tp>";
				sb.append("<Strd><CdtrRefInf>").append(typeXml).append("<Ref>").append(reference)
					.append("</Ref></CdtrRefInf></Strd>");
			}
			sb.append("</RmtInf>\n");
		}
		sb.append("    </TxDtls></NtryDtls>\n");
		sb.append("   </Ntry>\n");
	}

	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

}
