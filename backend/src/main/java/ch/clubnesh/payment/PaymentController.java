package ch.clubnesh.payment;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import tools.jackson.databind.json.JsonMapper;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.payment.CsvParsers.Mapping;
import ch.clubnesh.payment.Payments.AllocationInput;
import ch.clubnesh.payment.Payments.ImportLog;
import ch.clubnesh.payment.Payments.ImportResult;
import ch.clubnesh.payment.Payments.ManualPayment;
import ch.clubnesh.payment.Payments.OpenItems;
import ch.clubnesh.payment.Payments.Payment;
import ch.clubnesh.payment.Payments.Suggestion;

/** Payment import, reconciliation, open items and reminders: admin and treasurer (spec payment-reconciliation). */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
class PaymentController {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final PaymentImportService imports;
	private final PaymentService payments;
	private final ReminderService reminders;

	PaymentController(PaymentImportService imports, PaymentService payments, ReminderService reminders) {
		this.imports = imports;
		this.payments = payments;
		this.reminders = reminders;
	}

	// ---------------------------------------------------------------- import

	/**
	 * Imports a file. {@code format}: CAMT, BANK_CSV, RAISENOW or PAYPAL; {@code accountId} for the CSV formats;
	 * {@code mapping} (JSON) for a bank CSV whose account has no saved mapping yet.
	 */
	@PostMapping(path = "/api/payments/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<ImportResult> importFile(@RequestParam("file") MultipartFile file,
			@RequestParam("format") String format, @RequestParam(name = "accountId", required = false) UUID accountId,
			@RequestParam(name = "mapping", required = false) String mapping) throws IOException {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(imports.importFile(format, file.getOriginalFilename(), file.getBytes(), accountId, mapping(mapping)));
	}

	/** Bank CSV: columns, sample rows, the saved or guessed mapping and the credits it recognizes. */
	@PostMapping(path = "/api/payments/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	CsvParsers.Preview preview(@RequestParam("file") MultipartFile file, @RequestParam("accountId") UUID accountId,
			@RequestParam(name = "mapping", required = false) String mapping) throws IOException {
		return imports.preview(file.getBytes(), accountId, mapping(mapping));
	}

	@GetMapping("/api/payment-imports")
	List<ImportLog> logs() {
		return imports.logs();
	}

	@PostMapping("/api/payment-imports/{id}/undo")
	ImportLog undo(@PathVariable UUID id) {
		return imports.undo(id);
	}

	private static Mapping mapping(String json) {
		if (json == null || json.isBlank()) {
			return null;
		}
		try {
			return JSON.readValue(json, Mapping.class);
		}
		catch (RuntimeException e) {
			throw ApiException.validation("mapping", "error.payment.mapping.invalid");
		}
	}

	// ---------------------------------------------------------------- payments

	/**
	 * All payments, or with {@code review=true} the list "zu prüfen". Takeover payments of the Clubdesk invoice import
	 * only with {@code clubdesk=true} (or for one invoice).
	 */
	@GetMapping("/api/payments")
	List<Payment> list(@RequestParam(defaultValue = "false") boolean review,
			@RequestParam(required = false) UUID importId, @RequestParam(required = false) UUID invoiceId,
			@RequestParam(defaultValue = "false") boolean clubdesk) {
		return payments.list(review, importId, invoiceId, clubdesk);
	}

	@GetMapping("/api/payments/{id}")
	Payment get(@PathVariable UUID id) {
		return payments.get(id);
	}

	@GetMapping("/api/payments/{id}/suggestions")
	List<Suggestion> suggestions(@PathVariable UUID id) {
		return payments.suggestions(id);
	}

	record Allocate(List<AllocationInput> allocations) {
	}

	@PostMapping("/api/payments/{id}/allocations")
	Payment allocate(@PathVariable UUID id, @RequestBody Allocate body) {
		return payments.allocate(id, body.allocations());
	}

	@DeleteMapping("/api/payments/{id}/allocations/{invoiceId}")
	Payment unallocate(@PathVariable UUID id, @PathVariable UUID invoiceId) {
		return payments.unallocate(id, invoiceId);
	}

	record Settle(String reason) {
	}

	@PostMapping("/api/payments/{id}/settle")
	Payment settle(@PathVariable UUID id, @RequestBody Settle body) {
		return payments.settle(id, body.reason());
	}

	@DeleteMapping("/api/payments/{id}/settle")
	Payment unsettle(@PathVariable UUID id) {
		return payments.unsettle(id);
	}

	/** Cash or another payment entered by hand, for one invoice. */
	@PostMapping("/api/payments/manual")
	ResponseEntity<Payment> manual(@RequestBody ManualPayment body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(payments.manual(body));
	}

	// ---------------------------------------------------------------- open items and reminders

	@GetMapping("/api/open-items")
	OpenItems openItems(@RequestParam(required = false) UUID runId,
			@RequestParam(required = false) Integer reminderLevel,
			@RequestParam(defaultValue = "false") boolean overdue) {
		return payments.openItems(runId, reminderLevel, overdue);
	}

	record SendReminders(List<UUID> invoiceIds, Integer level) {
	}

	@PostMapping("/api/reminders")
	ReminderService.Result sendReminders(@RequestBody SendReminders body) {
		return reminders.send(body.invoiceIds(), body.level() == null ? 1 : body.level());
	}

	@GetMapping("/api/reminders")
	List<ReminderService.ReminderRow> reminders(@RequestParam(required = false) UUID batchId,
			@RequestParam(required = false) UUID invoiceId) {
		return reminders.list(batchId, invoiceId);
	}

	/** The reminders of a batch that go by post. */
	@GetMapping("/api/reminders/batches/{batchId}/pdf")
	ResponseEntity<byte[]> printPdf(@PathVariable UUID batchId) {
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename("Erinnerungen-Druck.pdf").build().toString())
			.body(reminders.printPdf(batchId));
	}

}
