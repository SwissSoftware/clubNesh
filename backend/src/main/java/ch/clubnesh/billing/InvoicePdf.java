package ch.clubnesh.billing;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.Utilities;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.PdfCopy;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Component;

import net.codecrete.qrbill.generator.Address;
import net.codecrete.qrbill.generator.Bill;
import net.codecrete.qrbill.generator.GraphicsFormat;
import net.codecrete.qrbill.generator.Language;
import net.codecrete.qrbill.generator.OutputSize;
import net.codecrete.qrbill.generator.QRBill;

import ch.clubnesh.billing.Invoices.Invoice;
import ch.clubnesh.billing.Invoices.Recipient;
import ch.clubnesh.billing.Invoices.Snapshot;
import ch.clubnesh.club.ClubSettingsService;

/**
 * The invoice as a one-page A4 PDF in the layout of the pilot club's Clubdesk invoice 1018 (spec membership-billing,
 * design decision 7): logo and club name top right, sender line above the recipient address on the left (window of a
 * C5 envelope), info block on the right, title, intro, table with total, closing and the QR payment part with
 * receipt at the bottom of the same page. Created on demand from the invoice snapshot and never stored.
 */
@Component
public class InvoicePdf {

	/** Height of the QR payment part at the bottom; the invoice content stays above it. */
	static final float PAYMENT_PART_MM = 105;

	private static final float LEFT = mm(20);
	private static final float RIGHT = PageSize.A4.getWidth() - mm(20);
	private static final Color GREY = new Color(0x55, 0x55, 0x55);
	private static final Color RED = new Color(0xB0, 0x00, 0x20);

	/** Draft values, shown until the invoice is issued. */
	public record Draft(Snapshot snapshot, String reference) {
	}

	private final ClubSettingsService settings;

	InvoicePdf(ClubSettingsService settings) {
		this.settings = settings;
	}

	/** One invoice; drafts need the current club and account data ({@code draft}), issued ones use their snapshot. */
	public byte[] render(Invoice invoice, Draft draft) {
		return render(invoice, draft, null);
	}

	/**
	 * As {@link #render(Invoice, Draft)}; {@code reminder} (1 or 2) turns it into a payment reminder over the open
	 * amount with the same reference (task 9.9).
	 */
	public byte[] render(Invoice invoice, Draft draft, Integer reminder) {
		Snapshot s = invoice.issued() || draft == null ? invoice.snapshot() : draft.snapshot();
		String reference = invoice.reference() != null ? invoice.reference() : draft == null ? null : draft.reference();
		BigDecimal amount = reminder == null ? invoice.total() : invoice.openAmount();

		var out = new ByteArrayOutputStream();
		var doc = new Document(PageSize.A4, LEFT, mm(20), mm(15), mm(PAYMENT_PART_MM));
		PdfWriter writer = PdfWriter.getInstance(doc, out);
		doc.addTitle("Rechnung " + (invoice.number() == null ? "Entwurf" : invoice.number()));
		doc.addAuthor(nz(s.clubName()));
		doc.open();
		PdfContentByte cb = writer.getDirectContent();

		Font normal = font(false, 10, null);
		Font small = font(false, 7.5f, GREY);
		Font bold = font(true, 10, null);

		// Payment part first, so the invoice text lies above it.
		byte[] qr = paymentPart(invoice, s, reference, amount);
		if (qr != null) {
			var reader = reader(qr);
			cb.addTemplate(writer.getImportedPage(reader, 1), 0, 0);
		}

		// Logo and club name, top right.
		float nameTop = 15;
		Optional<ClubSettingsService.Logo> logo = settings.logo();
		if (logo.isPresent()) {
			try {
				Image image = Image.getInstance(logo.get().bytes());
				image.scaleToFit(mm(50), mm(20));
				image.setAbsolutePosition(RIGHT - image.getScaledWidth(),
						PageSize.A4.getHeight() - mm(15) - image.getScaledHeight());
				cb.addImage(image);
				nameTop = 15 + Utilities.pointsToMillimeters(image.getScaledHeight()) + 2;
			}
			catch (Exception e) {
				// An unreadable logo never blocks an invoice.
			}
		}
		box(cb, new Phrase(nz(s.clubName()), font(true, 11, null)), RIGHT - mm(80), nameTop, 80, 8,
				Element.ALIGN_RIGHT);

		// Sender line and recipient (left window of a C5 envelope).
		String sender = String.join(", ", nonBlank(s.clubName(), s.clubStreet(),
				(nz(s.clubPostalCode()) + " " + nz(s.clubCity())).trim()));
		box(cb, new Phrase(sender, small), LEFT, 45, 85, 5, Element.ALIGN_LEFT);
		Recipient r = invoice.recipient();
		var address = new Phrase();
		for (String line : nonBlank(r.name(), r.attention(), r.street(), r.addressExtra(),
				(nz(r.postalCode()) + " " + nz(r.city())).trim(),
				r.country() == null || r.country().isBlank() || r.country().equalsIgnoreCase("CH")
						|| r.country().equalsIgnoreCase("Schweiz") ? null : r.country())) {
			address.add(new Phrase(line + "\n", normal));
		}
		box(cb, address, LEFT, 50, 85, 30, Element.ALIGN_LEFT);

		// Info block on the right.
		var info = new PdfPTable(new float[] { 45, 55 });
		info.setTotalWidth(mm(70));
		String number = invoice.number() == null ? "Entwurf" : String.valueOf(invoice.number());
		infoRow(info, reminder == null ? "Rechnungsnummer" : "Rechnung", number, normal);
		infoRow(info, "Datum", InvoiceService.DATE.format(invoice.invoiceDate()), normal);
		infoRow(info, "Zahlbar bis", InvoiceService.DATE.format(invoice.dueDate()), normal);
		info.writeSelectedRows(0, -1, RIGHT - mm(70), PageSize.A4.getHeight() - mm(50), cb);

		// Body: salutation, title, intro, positions, total, closing.
		var body = new ColumnText(cb);
		body.setSimpleColumn(LEFT, mm(PAYMENT_PART_MM + 4), RIGHT, PageSize.A4.getHeight() - mm(88));
		if (invoice.number() == null) {
			body.addElement(new Paragraph("ENTWURF – nicht bezahlen", font(true, 12, RED)));
		}
		if (reminder != null) {
			body.addElement(new Paragraph(reminder == 1 ? "Zahlungserinnerung" : "Mahnung", font(true, 12, RED)));
		}
		body.addElement(spaced(new Paragraph(nz(r.salutation()) + ",", normal), 0));
		body.addElement(spaced(new Paragraph(invoice.title(), font(true, 12, null)), 8));
		String intro = reminder == null ? s.introText()
				: "Leider haben wir für die folgende Rechnung noch keine vollständige Zahlung erhalten. Wir bitten Sie, "
						+ "den offenen Betrag von CHF " + money(amount) + " mit dem untenstehenden Zahlteil zu begleichen.";
		if (intro != null && !intro.isBlank()) {
			body.addElement(spaced(new Paragraph(intro, normal), 6));
		}
		body.addElement(table(invoice, amount, reminder != null, normal, bold));
		if (s.closingText() != null && !s.closingText().isBlank()) {
			body.addElement(spaced(new Paragraph(s.closingText(), normal), 10));
		}
		body.addElement(spaced(new Paragraph(nz(s.clubName()), normal), 4));
		body.go();

		doc.close();
		return out.toByteArray();
	}

	/** Several invoices in one PDF, one per page (collective PDF for printing). */
	public static byte[] merge(List<byte[]> pdfs) {
		var out = new ByteArrayOutputStream();
		var doc = new Document(PageSize.A4);
		var copy = new PdfCopy(doc, out);
		doc.open();
		for (byte[] pdf : pdfs) {
			var reader = reader(pdf);
			for (int p = 1; p <= reader.getNumberOfPages(); p++) {
				try {
					copy.addPage(copy.getImportedPage(reader, p));
				}
				catch (java.io.IOException e) {
					throw new java.io.UncheckedIOException(e);
				}
			}
		}
		if (pdfs.isEmpty()) {
			doc.add(new Paragraph("Keine Rechnungen."));
		}
		doc.close();
		return out.toByteArray();
	}

	/** File name of an invoice PDF. */
	public static String fileName(Invoice invoice) {
		return "Rechnung-" + (invoice.number() == null ? "Entwurf-" + invoice.id().toString().substring(0, 8)
				: invoice.number()) + ".pdf";
	}

	// ---------------------------------------------------------------- payment part

	/** The QR bill for the invoice (also used by tests to decode the QR code). */
	static Bill bill(Invoice invoice, Snapshot s, String reference, BigDecimal amount) {
		if (s.accountIban() == null) {
			return null;
		}
		var bill = new Bill();
		bill.setAccount(s.accountIban());
		bill.setCurrency("CHF");
		bill.setAmount(amount != null && amount.signum() > 0 ? amount.setScale(2, RoundingMode.HALF_UP) : null);
		var creditor = new Address();
		creditor.setName(s.accountHolderName());
		creditor.setStreet(blank(s.accountHolderStreet()));
		creditor.setPostalCode(s.accountHolderPostalCode());
		creditor.setTown(s.accountHolderCity());
		creditor.setCountryCode(s.accountHolderCountry() == null ? "CH" : s.accountHolderCountry());
		bill.setCreditor(creditor);
		bill.setReference(reference);
		Recipient r = invoice.recipient();
		if (blank(r.postalCode()) != null && blank(r.city()) != null) {
			var debtor = new Address();
			debtor.setName(truncate(r.name(), 70));
			debtor.setStreet(blank(r.street()));
			debtor.setPostalCode(r.postalCode().trim());
			debtor.setTown(truncate(r.city().trim(), 35));
			debtor.setCountryCode("CH");
			bill.setDebtor(debtor);
		}
		bill.setUnstructuredMessage(truncate(additionalInformation(invoice), 140));
		bill.getFormat().setLanguage(Language.DE);
		return bill;
	}

	/** "Rechnungsnummer: <Nr>" and the title (spec membership-billing). */
	static String additionalInformation(Invoice invoice) {
		return "Rechnungsnummer: " + (invoice.number() == null ? "Entwurf" : invoice.number()) + " / "
				+ invoice.title();
	}

	private static byte[] paymentPart(Invoice invoice, Snapshot s, String reference, BigDecimal amount) {
		Bill bill = bill(invoice, s, reference, amount);
		if (bill == null || reference == null) {
			return null;
		}
		bill.getFormat().setOutputSize(OutputSize.A4_PORTRAIT_SHEET);
		bill.getFormat().setGraphicsFormat(GraphicsFormat.PDF);
		return QRBill.generate(bill);
	}

	// ---------------------------------------------------------------- layout helpers

	private static PdfPTable table(Invoice invoice, BigDecimal amount, boolean reminder, Font normal, Font bold) {
		var table = new PdfPTable(new float[] { 8, 50, 12, 15, 15 });
		table.setWidthPercentage(100);
		table.setSpacingBefore(10);
		table.setHeaderRows(1);
		String[] head = { "Pos", "Beschreibung", "Menge", "Einzelpreis", "Preis (CHF)" };
		for (int i = 0; i < head.length; i++) {
			table.addCell(cell(head[i], bold, i == 1 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT, true));
		}
		for (Invoices.Line l : invoice.lines()) {
			table.addCell(cell(String.valueOf(l.position()), normal, Element.ALIGN_RIGHT, false));
			table.addCell(cell(l.description(), normal, Element.ALIGN_LEFT, false));
			table.addCell(cell(quantity(l.quantity()), normal, Element.ALIGN_RIGHT, false));
			table.addCell(cell(money(l.unitPrice()), normal, Element.ALIGN_RIGHT, false));
			table.addCell(cell(money(l.amount()), normal, Element.ALIGN_RIGHT, false));
		}
		if (reminder && invoice.paid().signum() > 0) {
			totalRow(table, "Total", invoice.total(), normal);
			totalRow(table, "Bereits bezahlt", invoice.paid().negate(), normal);
			totalRow(table, "Offener Betrag CHF", amount, bold);
		}
		else {
			totalRow(table, "Total CHF", amount, bold);
		}
		return table;
	}

	private static void totalRow(PdfPTable table, String label, BigDecimal amount, Font font) {
		var labelCell = cell(label, font, Element.ALIGN_LEFT, true);
		labelCell.setColspan(4);
		table.addCell(labelCell);
		table.addCell(cell(money(amount), font, Element.ALIGN_RIGHT, true));
	}

	private static void infoRow(PdfPTable table, String label, String value, Font font) {
		table.addCell(cell(label, font, Element.ALIGN_LEFT, false));
		table.addCell(cell(value, font, Element.ALIGN_LEFT, false));
	}

	private static PdfPCell cell(String text, Font font, int align, boolean line) {
		var cell = new PdfPCell(new Phrase(text, font));
		cell.setHorizontalAlignment(align);
		cell.setBorder(line ? Rectangle.TOP | Rectangle.BOTTOM : Rectangle.NO_BORDER);
		cell.setPaddingTop(2);
		cell.setPaddingBottom(3);
		return cell;
	}

	private static Paragraph spaced(Paragraph p, float before) {
		p.setSpacingBefore(before);
		return p;
	}

	/** Text in a box {@code topMm} from the top of the page. */
	private static void box(PdfContentByte cb, Phrase text, float x, float topMm, float widthMm, float heightMm,
			int align) {
		float top = PageSize.A4.getHeight() - mm(topMm);
		var column = new ColumnText(cb);
		column.setSimpleColumn(text, x, top - mm(heightMm), x + mm(widthMm), top, 12.5f, align);
		column.go();
	}

	private static Font font(boolean bold, float size, Color color) {
		var font = new Font(bold ? PdfFonts.bold() : PdfFonts.regular(), size);
		if (color != null) {
			font.setColor(color);
		}
		return font;
	}

	/** Swiss format with apostrophes, e.g. 1'600.00. */
	public static String money(BigDecimal amount) {
		var symbols = new DecimalFormatSymbols(Locale.ROOT);
		symbols.setGroupingSeparator('\'');
		symbols.setDecimalSeparator('.');
		return new DecimalFormat("#,##0.00", symbols).format(amount == null ? BigDecimal.ZERO : amount);
	}

	private static String quantity(BigDecimal q) {
		return q.stripTrailingZeros().scale() <= 0 ? q.setScale(0, RoundingMode.UNNECESSARY).toPlainString()
				: q.stripTrailingZeros().toPlainString();
	}

	private static List<String> nonBlank(String... parts) {
		var list = new ArrayList<String>();
		for (String p : parts) {
			if (p != null && !p.isBlank()) {
				list.add(p.trim());
			}
		}
		return list;
	}

	private static PdfReader reader(byte[] pdf) {
		try {
			return new PdfReader(pdf);
		}
		catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static float mm(float mm) {
		return Utilities.millimetersToPoints(mm);
	}

	private static String nz(String s) {
		return s == null ? "" : s;
	}

	private static String blank(String s) {
		return s == null || s.isBlank() ? null : s.trim();
	}

	private static String truncate(String s, int max) {
		return s == null || s.length() <= max ? s : s.substring(0, max);
	}

}
