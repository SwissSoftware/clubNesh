package ch.clubnesh.member;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.member.MemberImportService.Preview;
import ch.clubnesh.member.MemberImportService.Protocol;
import ch.clubnesh.member.RemarkKeys.RemarkKey;

/** Member import: upload shows a preview, confirm writes and returns the protocol. Admin only. */
@RestController
@RequestMapping("/api/member-imports")
@PreAuthorize("hasRole('ADMIN')")
class MemberImportController {

	private final MemberImportService imports;
	private final RemarkKeys remarkKeys;

	MemberImportController(MemberImportService imports, RemarkKeys remarkKeys) {
		this.imports = imports;
		this.remarkKeys = remarkKeys;
	}

	@PostMapping
	ResponseEntity<Preview> upload(@RequestParam("file") MultipartFile file) throws IOException {
		if (file.isEmpty()) {
			throw ApiException.validation("file", "error.import.empty");
		}
		return ResponseEntity.status(HttpStatus.CREATED).body(imports.upload(file.getOriginalFilename(), file.getBytes()));
	}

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

	record Confirm(Set<Integer> skipLines) {
	}

	@PostMapping("/{id}/confirm")
	Protocol confirm(@PathVariable UUID id, @RequestBody(required = false) Confirm body) {
		return imports.confirm(id, body == null ? Set.of() : body.skipLines());
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> discard(@PathVariable UUID id) {
		imports.discard(id);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/remark-keys")
	List<RemarkKey> remarkKeys() {
		return remarkKeys.list();
	}

	@PutMapping("/remark-keys")
	List<RemarkKey> saveRemarkKeys(@RequestBody List<RemarkKey> keys) {
		return remarkKeys.save(keys);
	}

}
