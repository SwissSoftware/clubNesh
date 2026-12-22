package ch.clubnesh.billing;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.billing.Invoices.DraftInput;
import ch.clubnesh.billing.Invoices.Invoice;
import ch.clubnesh.billing.Invoices.Row;
import ch.clubnesh.billing.Invoices.Run;
import ch.clubnesh.billing.Invoices.RunCreated;
import ch.clubnesh.billing.Invoices.RunInput;
import ch.clubnesh.billing.Invoices.SingleInput;
import ch.clubnesh.common.CsvWriter;

/** Invoice runs, invoices and their PDFs for treasurer and admin (spec membership-billing). */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
class InvoiceController {

	private final InvoiceService invoices;
	private final InvoiceRunIssuer issuer;
	private final InvoiceDocuments documents;
	private final Clock clock;

	InvoiceController(InvoiceService invoices, InvoiceRunIssuer issuer, InvoiceDocuments documents, Clock clock) {
		this.invoices = invoices;
		this.issuer = issuer;
		this.documents = documents;
		this.clock = clock;
	}

	// ---------------------------------------------------------------- runs

	@GetMapping("/api/invoice-runs")
	List<Run> runs() {
		return invoices.runs();
	}

	@PostMapping("/api/invoice-runs")
	ResponseEntity<RunCreated> createRun(@RequestBody RunInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(invoices.createRun(body));
	}

	record RunDetail(Run run, List<Row> invoices) {
	}

	@GetMapping("/api/invoice-runs/{id}")
	RunDetail run(@PathVariable UUID id) {
		return new RunDetail(invoices.run(id), invoices.list(null, id, null, null, null));
	}

	@DeleteMapping("/api/invoice-runs/{id}")
	ResponseEntity<Void> deleteRun(@PathVariable UUID id) {
		invoices.deleteRun(id);
		return ResponseEntity.noContent().build();
	}

	/** "Freigeben und versenden": starts the background job; poll the run for progress. */
	@PostMapping("/api/invoice-runs/{id}/issue")
	ResponseEntity<Run> issueRun(@PathVariable UUID id) {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(issuer.start(id));
	}

	/** Collective PDF: the invoices to print ({@code printOnly}, default) or all issued invoices of the run. */
	@GetMapping("/api/invoice-runs/{id}/pdf")
	ResponseEntity<byte[]> runPdf(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean printOnly) {
		return file(documents.runPdf(id, printOnly), "Rechnungen-" + (printOnly ? "Post" : "alle") + ".pdf",
				MediaType.APPLICATION_PDF);
	}

	@GetMapping("/api/invoice-runs/{id}/zip")
	ResponseEntity<byte[]> runZip(@PathVariable UUID id) {
		return file(documents.runZip(id), "Rechnungen.zip", MediaType.parseMediaType("application/zip"));
	}

	// ---------------------------------------------------------------- invoices

	@GetMapping("/api/invoices")
	List<Row> list(@RequestParam(required = false) String state, @RequestParam(required = false) UUID runId,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean missingEmail) {
		return invoices.list(state, runId, from, to, q, missingEmail);
	}

	/** The overview with the same filters as CSV. */
	@GetMapping("/api/invoices/export")
	ResponseEntity<byte[]> export(@RequestParam(required = false) String state,
			@RequestParam(required = false) UUID runId,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
			@RequestParam(required = false) String q) {
		var out = new ByteArrayOutputStream();
		var csv = CsvWriter.open(out);
		csv.row("Nummer", "Empfänger", "Titel", "Lauf", "Betrag", "Bezahlt", "Offen", "Fällig", "Status", "Versand",
				"Mahnstufe", "Herkunft", "Ohne Mitglied");
		for (Row r : invoices.list(state, runId, from, to, q)) {
			csv.row(r.number() == null ? "" : r.number(), r.recipientName(), r.title(),
					r.runTitle() == null ? "" : r.runTitle(), r.total(), r.paid(), r.openAmount(),
					InvoiceService.DATE.format(r.dueDate()), r.state(), r.deliveryStatus(), r.reminderLevel(),
					Invoices.SOURCE_CLUBDESK.equals(r.source()) ? "Clubdesk" : "ClubNesh", r.noMember() ? "ja" : "");
		}
		csv.flush();
		return file(out.toByteArray(), "rechnungen-" + LocalDate.now(clock) + ".csv",
				new MediaType("text", "csv", StandardCharsets.UTF_8));
	}

	@GetMapping("/api/invoices/{id}")
	Invoice get(@PathVariable UUID id) {
		return invoices.get(id);
	}

	@PostMapping("/api/invoices")
	ResponseEntity<Invoice> create(@RequestBody SingleInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(invoices.createSingle(body));
	}

	@PutMapping("/api/invoices/{id}")
	Invoice update(@PathVariable UUID id, @RequestBody DraftInput body) {
		return invoices.updateDraft(id, body);
	}

	@DeleteMapping("/api/invoices/{id}")
	ResponseEntity<Void> delete(@PathVariable UUID id) {
		invoices.deleteDraft(id);
		return ResponseEntity.noContent().build();
	}

	/** Issues and sends a single draft. */
	@PostMapping("/api/invoices/{id}/issue")
	Invoice issue(@PathVariable UUID id) {
		return invoices.issueSingle(id);
	}

	@GetMapping("/api/invoices/{id}/pdf")
	ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
		Invoice invoice = invoices.get(id);
		return file(documents.pdf(id), InvoicePdf.fileName(invoice), MediaType.APPLICATION_PDF);
	}

	record Reason(String reason) {
	}

	@PostMapping("/api/invoices/{id}/cancel")
	Invoice cancel(@PathVariable UUID id, @RequestBody Reason body) {
		return invoices.cancel(id, body.reason());
	}

	record Resend(String email) {
	}

	@PostMapping("/api/invoices/{id}/resend")
	Invoice resend(@PathVariable UUID id, @RequestBody(required = false) Resend body) {
		return invoices.resend(id, body == null ? null : body.email());
	}

	@PostMapping("/api/invoices/{id}/to-print")
	Invoice toPrint(@PathVariable UUID id) {
		return invoices.toPrint(id);
	}

	private static ResponseEntity<byte[]> file(byte[] content, String name, MediaType type) {
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
			.contentType(type)
			.body(content);
	}

}
