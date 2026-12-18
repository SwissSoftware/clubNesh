package ch.clubnesh.export;

import java.io.IOException;
import java.nio.file.Files;
import java.util.UUID;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.export.DataExportService.ExportStatus;

/** Data export of the club for its admin (spec club-tenancy, "Vereinsdaten exportieren"). */
@RestController
@RequestMapping("/api/exports")
class DataExportController {

	private final DataExportService exports;

	DataExportController(DataExportService exports) {
		this.exports = exports;
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<ExportStatus> request() {
		return ResponseEntity.status(HttpStatus.ACCEPTED).body(exports.request());
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ExportStatus status(@PathVariable UUID id) {
		return exports.status(id);
	}

	/** The download link from the request response and the mail; valid 24 hours, no login needed. */
	@GetMapping("/download/{token}")
	ResponseEntity<Resource> download(@PathVariable String token) throws IOException {
		var file = exports.download(token).orElseThrow(() -> ApiException.notFound("export"));
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType("application/zip"))
			.contentLength(Files.size(file))
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename("clubnesh-export.zip").build().toString())
			.body(new FileSystemResource(file));
	}

}
