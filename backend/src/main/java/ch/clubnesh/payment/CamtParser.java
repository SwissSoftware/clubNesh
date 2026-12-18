package ch.clubnesh.payment;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipInputStream;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.springframework.http.HttpStatus;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Iban;

/**
 * ISO 20022 camt.053 and camt.054, versions .001.04 to .001.08, as XML or packed in a ZIP (task 9.2). The parser
 * works on local element names, so all versions share one code path; only credits ({@code CRDT}) are returned.
 * Each transaction detail of an entry is one payment (batch bookings).
 */
public final class CamtParser {

	private static final XMLInputFactory FACTORY = XMLInputFactory.newFactory();

	static {
		FACTORY.setProperty(XMLInputFactory.SUPPORT_DTD, false);
		FACTORY.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
		FACTORY.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
	}

	private CamtParser() {
	}

	public static List<ParsedCredit> parse(byte[] content) {
		if (content.length > 4 && content[0] == 'P' && content[1] == 'K') {
			var credits = new ArrayList<ParsedCredit>();
			int documents = 0;
			try (var zip = new ZipInputStream(new ByteArrayInputStream(content))) {
				for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
					if (!e.isDirectory() && e.getName().toLowerCase(Locale.ROOT).endsWith(".xml")) {
						credits.addAll(parseXml(zip.readAllBytes()));
						documents++;
					}
				}
			}
			catch (IOException e) {
				throw invalid();
			}
			if (documents == 0) {
				throw invalid();
			}
			return credits;
		}
		return parseXml(content);
	}

	static ApiException invalid() {
		return ApiException.of(HttpStatus.BAD_REQUEST, "error.payment.invalidCamt");
	}

	/** State of the current {@code Ntry} while reading. */
	private static final class Entry {

		String indicator;
		BigDecimal amount;
		LocalDate bookingDate;
		String status;
		String reference;
		String additionalInfo;
		final List<Tx> transactions = new ArrayList<>();

	}

	private static final class Tx {

		BigDecimal amount;
		String indicator;
		String reference;
		String creditorReference;
		String debtor;
		final List<String> address = new ArrayList<>();
		final List<String> unstructured = new ArrayList<>();

	}

	private static List<ParsedCredit> parseXml(byte[] xml) {
		var credits = new ArrayList<ParsedCredit>();
		XMLStreamReader r;
		try {
			r = FACTORY.createXMLStreamReader(new ByteArrayInputStream(xml));
		}
		catch (XMLStreamException e) {
			throw invalid();
		}
		try {
			Deque<String> path = new ArrayDeque<>();
			boolean camt = false;
			String iban = null;
			boolean report = false;
			Entry entry = null;
			Tx tx = null;
			// Debtor and address only inside RltdPties/Dbtr (not Cdtr or UltmtDbtr).
			while (r.hasNext()) {
				int event = r.next();
				if (event == XMLStreamConstants.START_ELEMENT) {
					String name = r.getLocalName();
					if (path.isEmpty()) {
						String ns = r.getNamespaceURI() == null ? "" : r.getNamespaceURI();
						camt = "Document".equals(name) && (ns.contains("camt.053.001.0") || ns.contains("camt.054.001.0"));
						if (!camt) {
							throw invalid();
						}
					}
					path.push(name);
					switch (name) {
						case "Stmt", "Ntfctn", "Rpt" -> {
							report = true;
							iban = null;
						}
						case "Ntry" -> entry = new Entry();
						case "TxDtls" -> {
							tx = new Tx();
							if (entry != null) {
								entry.transactions.add(tx);
							}
						}
						default -> {
							// Text elements are read on their own START_ELEMENT below.
						}
					}
					if (isText(name)) {
						String text = readText(r);
						path.pop();
						handleText(path, name, text, entry, tx);
						if ("IBAN".equals(name) && parent(path, 1, "Id") && parent(path, 2, "Acct") && entry == null) {
							iban = Iban.normalize(text);
						}
					}
				}
				else if (event == XMLStreamConstants.END_ELEMENT) {
					String name = path.pop();
					if ("Ntry".equals(name) && entry != null) {
						if (iban == null) {
							throw invalid();
						}
						addCredits(credits, iban, entry);
						entry = null;
					}
					else if ("TxDtls".equals(name)) {
						tx = null;
					}
				}
			}
			if (!camt || !report) {
				throw invalid();
			}
			return credits;
		}
		catch (XMLStreamException | RuntimeException e) {
			if (e instanceof ApiException api) {
				throw api;
			}
			throw invalid();
		}
	}

	/** All character data up to the end of the current element (also of children, e.g. {@code <Sts><Cd>}). */
	private static String readText(XMLStreamReader r) throws XMLStreamException {
		var sb = new StringBuilder();
		int depth = 1;
		while (depth > 0) {
			int event = r.next();
			if (event == XMLStreamConstants.START_ELEMENT) {
				depth++;
			}
			else if (event == XMLStreamConstants.END_ELEMENT) {
				depth--;
			}
			else if (event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) {
				sb.append(r.getText());
			}
		}
		return sb.toString().trim();
	}

	private static boolean isText(String name) {
		return switch (name) {
			case "IBAN", "Amt", "CdtDbtInd", "Dt", "DtTm", "AcctSvcrRef", "Nm", "StrtNm", "BldgNb", "PstCd",
					"TwnNm", "AdrLine", "Ustrd", "Ref", "AddtlNtryInf", "Prtry", "Sts" -> true;
			default -> false;
		};
	}

	/** {@code path} holds the ancestors (innermost first) of the text element {@code name}. */
	private static void handleText(Deque<String> path, String name, String text, Entry entry, Tx tx) {
		if (entry == null) {
			return;
		}
		String parent = path.peek();
		if (tx == null) {
			switch (name) {
				case "Amt" -> {
					if ("Ntry".equals(parent)) {
						entry.amount = new BigDecimal(text);
					}
				}
				case "CdtDbtInd" -> {
					if ("Ntry".equals(parent)) {
						entry.indicator = text;
					}
				}
				case "Dt", "DtTm" -> {
					if ("BookgDt".equals(parent)) {
						entry.bookingDate = LocalDate.parse(text.substring(0, 10));
					}
				}
				// Up to .001.07 the text, from .001.08 in <Cd>.
				case "Sts" -> entry.status = text;
				case "AcctSvcrRef" -> {
					if ("Ntry".equals(parent)) {
						entry.reference = text;
					}
				}
				case "AddtlNtryInf" -> entry.additionalInfo = text;
				default -> {
				}
			}
			return;
		}
		boolean inDebtor = path.contains("Dbtr") && path.contains("RltdPties");
		switch (name) {
			case "Amt" -> {
				if ("TxDtls".equals(parent) || "TxAmt".equals(parent) && path.contains("AmtDtls")) {
					if (tx.amount == null) {
						tx.amount = new BigDecimal(text);
					}
				}
			}
			case "CdtDbtInd" -> {
				if ("TxDtls".equals(parent)) {
					tx.indicator = text;
				}
			}
			case "AcctSvcrRef" -> {
				if ("Refs".equals(parent)) {
					tx.reference = text;
				}
			}
			case "Nm" -> {
				if (inDebtor && tx.debtor == null) {
					tx.debtor = text;
				}
			}
			case "StrtNm", "BldgNb", "PstCd", "TwnNm", "AdrLine" -> {
				if (inDebtor && !text.isEmpty()) {
					tx.address.add(text);
				}
			}
			case "Ustrd" -> tx.unstructured.add(text);
			case "Ref" -> {
				if ("CdtrRefInf".equals(parent)) {
					tx.creditorReference = text.replace(" ", "");
				}
			}
			default -> {
			}
		}
	}

	private static boolean parent(Deque<String> path, int level, String name) {
		var it = path.iterator();
		for (int i = 1; i < level && it.hasNext(); i++) {
			it.next();
		}
		return it.hasNext() && name.equals(it.next());
	}

	private static void addCredits(List<ParsedCredit> credits, String iban, Entry e) {
		if (e.status != null && !"BOOK".equals(e.status)) {
			return;
		}
		if (!"CRDT".equals(e.indicator) || e.bookingDate == null || e.amount == null) {
			return;
		}
		if (e.transactions.isEmpty()) {
			credits.add(new ParsedCredit(iban, e.bookingDate, e.amount, null, null, null, null, null, null,
					e.additionalInfo, "bank", e.reference));
			return;
		}
		int index = 0;
		for (Tx t : e.transactions) {
			index++;
			if (t.indicator != null && !"CRDT".equals(t.indicator)) {
				continue;
			}
			BigDecimal amount = t.amount != null ? t.amount : e.amount;
			String id = t.reference != null ? t.reference
					: e.reference == null ? null : e.transactions.size() == 1 ? e.reference : e.reference + "/" + index;
			String message = t.unstructured.isEmpty() ? e.additionalInfo : String.join(" ", t.unstructured);
			credits.add(new ParsedCredit(iban, e.bookingDate, amount, null, t.creditorReference, t.debtor,
					t.address.isEmpty() ? null : String.join(", ", t.address), null, null, message, "bank", id));
		}
	}

}
