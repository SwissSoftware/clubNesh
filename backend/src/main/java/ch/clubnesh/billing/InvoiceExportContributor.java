package ch.clubnesh.billing;

import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.springframework.stereotype.Component;

import ch.clubnesh.billing.Invoices.Row;
import ch.clubnesh.common.CsvWriter;
import ch.clubnesh.export.ExportContributor;

/**
 * Invoices in the data export (task 8.11): a readable {@code invoices.csv} with state and open amount, and the PDFs of
 * all issued and cancelled invoices in {@code pdf/}. The raw tables are exported anyway.
 */
@Component
class InvoiceExportContributor implements ExportContributor {

	private final InvoiceService invoices;
	private final InvoiceDocuments documents;

	InvoiceExportContributor(InvoiceService invoices, InvoiceDocuments documents) {
		this.invoices = invoices;
		this.documents = documents;
	}

	@Override
	public void contribute(ZipOutputStream zip) throws IOException {
		zip.putNextEntry(new ZipEntry("invoices.csv"));
		var csv = CsvWriter.open(zip);
		csv.row("id", "number", "recipient", "title", "run", "total", "paid", "open", "due_date", "status",
				"state", "delivery", "reminder_level", "source", "no_member");
		for (Row r : invoices.list(null, null, null, null, null)) {
			csv.row(r.id(), r.number() == null ? "" : r.number(), r.recipientName(), r.title(),
					r.runTitle() == null ? "" : r.runTitle(), r.total(), r.paid(), r.openAmount(), r.dueDate(),
					r.status(), r.state(), r.deliveryStatus(), r.reminderLevel(), r.source(), r.noMember());
		}
		csv.flush();
		zip.closeEntry();
		documents.writeAll(zip, "pdf/");
	}

}
