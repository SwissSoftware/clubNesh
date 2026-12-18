package ch.clubnesh.billing;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.billing.Invoices.Invoice;
import ch.clubnesh.billing.Invoices.Snapshot;
import ch.clubnesh.club.ClubSettingsService;
import ch.clubnesh.club.PaymentAccountService;
import ch.clubnesh.common.Counters;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.mail.MailAttachments;
import ch.clubnesh.mail.MailStatusListener;

/**
 * PDFs of invoices: single, collective PDF for printing and ZIP per run (spec membership-billing, "PDF-Download"). Also
 * attaches the PDF to invoice mails when the outbox sends them, and writes the send status back to the invoice.
 */
@Service
@Transactional(readOnly = true)
public class InvoiceDocuments implements MailAttachments, MailStatusListener {

	private final JdbcClient jdbc;
	private final InvoiceService invoices;
	private final InvoicePdf pdf;
	private final ClubSettingsService club;
	private final PaymentAccountService accounts;
	private final Counters counters;
	private final TransactionTemplate tx;

	InvoiceDocuments(JdbcClient jdbc, InvoiceService invoices, InvoicePdf pdf, ClubSettingsService club,
			PaymentAccountService accounts, Counters counters, TransactionTemplate tx) {
		this.jdbc = jdbc;
		this.invoices = invoices;
		this.pdf = pdf;
		this.club = club;
		this.accounts = accounts;
		this.counters = counters;
		this.tx = tx;
	}

	/** The PDF of one invoice; a draft shows the current club data and the reference it would probably get. */
	public byte[] pdf(UUID id) {
		return render(invoices.get(id));
	}

	byte[] render(Invoice invoice) {
		if (invoice.issued() || "CANCELLED".equals(invoice.status())) {
			return pdf.render(invoice, null);
		}
		return pdf.render(invoice, draft());
	}

	/** Current club and default account, used for draft previews. */
	private InvoicePdf.Draft draft() {
		var s = club.get();
		var account = accounts.defaultAccount().orElse(null);
		String reference = null;
		if (account != null) {
			long next = counters.peek(Counters.INVOICE);
			reference = account.qrIban() ? PaymentReferences.qrReference(account.referencePrefix(), next)
					: PaymentReferences.creditorReference(next);
		}
		return new InvoicePdf.Draft(new Snapshot(s.name(), s.street(), s.postalCode(), s.city(), s.contactEmail(),
				s.invoiceIntro(), s.invoiceClosing(), account == null ? null : account.id(),
				account == null ? null : account.iban(), account == null ? null : account.holderName(),
				account == null ? null : account.holderStreet(), account == null ? null : account.holderPostalCode(),
				account == null ? null : account.holderCity(), account == null ? null : account.holderCountry()),
				reference);
	}

	/** Collective PDF of a run: by default the invoices to print (no e-mail), or all issued invoices. */
	public byte[] runPdf(UUID runId, boolean printOnly) {
		invoices.run(runId);
		List<byte[]> pages = invoices.ofRun(runId).stream()
			.filter(i -> i.issued() && (!printOnly || "PRINT".equals(i.deliveryStatus())))
			.map(this::render)
			.toList();
		return InvoicePdf.merge(pages);
	}

	/** ZIP with one PDF per issued invoice of the run. */
	public byte[] runZip(UUID runId) {
		invoices.run(runId);
		var out = new ByteArrayOutputStream();
		try (var zip = new ZipOutputStream(out)) {
			for (Invoice i : invoices.ofRun(runId)) {
				if (!i.issued()) {
					continue;
				}
				zip.putNextEntry(new ZipEntry(InvoicePdf.fileName(i)));
				zip.write(render(i));
				zip.closeEntry();
			}
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	/** All issued or cancelled invoices of the club as PDFs into an export ZIP folder. */
	void writeAll(ZipOutputStream zip, String folder) throws IOException {
		for (UUID id : jdbc.sql("SELECT id FROM invoice WHERE status <> 'DRAFT' ORDER BY number").query(UUID.class)
			.list()) {
			Invoice i = invoices.get(id);
			zip.putNextEntry(new ZipEntry(folder + InvoicePdf.fileName(i)));
			zip.write(render(i));
			zip.closeEntry();
		}
	}

	// ---------------------------------------------------------------- outbox

	@Override
	@Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
	public List<Attachment> attachments(String kind, UUID refId, UUID clubId) {
		if (!InvoiceService.MAIL_KIND.equals(kind) || refId == null || clubId == null) {
			return List.of();
		}
		return TenantContext.callAs(clubId, () -> tx.execute(s -> {
			Invoice i = invoices.get(refId);
			return List.of(new Attachment(InvoicePdf.fileName(i), "application/pdf", render(i)));
		}));
	}

	@Override
	@Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
	public void mailFinished(String kind, UUID refId, UUID clubId, boolean sent, String error) {
		if (!InvoiceService.MAIL_KIND.equals(kind) || refId == null || clubId == null) {
			return;
		}
		TenantContext.runAs(clubId, () -> tx.executeWithoutResult(s -> invoices.deliveryFinished(refId, sent, error)));
	}

}
