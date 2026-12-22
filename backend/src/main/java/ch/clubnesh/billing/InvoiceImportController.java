package ch.clubnesh.billing;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ch.clubnesh.billing.InvoiceImportService.Preview;
import ch.clubnesh.billing.InvoiceImportService.Protocol;
import ch.clubnesh.common.ApiException;

/**
 * Import of the Clubdesk invoice export (spec invoice-import): upload shows a preview, confirm writes, undo removes.
 * Admin and treasurer only; files up to 10 MB ({@code spring.servlet.multipart}).
 */
@RestController
@RequestMapping("/api/invoice-imports")
@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
class InvoiceImportController {

	private final InvoiceImportService imports;

	InvoiceImportController(InvoiceImportService imports) {
		this.imports = imports;
	}

	/** Uploads the CSV; {@code accountId} is the payment account of the invoices (default: the default account). */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<Preview> upload(@RequestParam("file") MultipartFile file,
			@RequestParam(name = "accountId", required = false) UUID accountId) throws IOException {
		if (file.isEmpty()) {
			throw ApiException.validation("file", "error.import.empty");
		}
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(imports.upload(file.getOriginalFilename(), file.getBytes(), accountId));
	}

	/** The protocol: confirmed and undone imports. */
	@GetMapping
	List<Protocol> protocols() {
		return imports.protocols();
	}

	@GetMapping("/{id}")
	Protocol protocol(@PathVariable UUID id) {
		return imports.protocol(id);
	}

	@GetMapping("/{id}/preview")
	Preview preview(@PathVariable UUID id) {
		return imports.preview(id);
	}

	@PostMapping("/{id}/confirm")
	Protocol confirm(@PathVariable UUID id) {
		return imports.confirm(id);
	}

	@PostMapping("/{id}/undo")
	Protocol undo(@PathVariable UUID id) {
		return imports.undo(id);
	}

	/** Discards a preview. */
	@DeleteMapping("/{id}")
	ResponseEntity<Void> discard(@PathVariable UUID id) {
		imports.discard(id);
		return ResponseEntity.noContent().build();
	}

}
