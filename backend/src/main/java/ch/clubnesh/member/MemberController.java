package ch.clubnesh.member;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.member.CustomFieldService.CustomField;
import ch.clubnesh.member.MemberSearch.Filter;
import ch.clubnesh.member.MemberSearch.MemberRow;

/**
 * Members for admin (read and write) and treasurer (read only). Trainers see members only through their groups
 * (task 5.4), without address and invoice data.
 */
@RestController
class MemberController {

	private final MemberService members;
	private final MemberSearch search;
	private final CustomFieldService customFields;
	private final MemberExport export;
	private final MemberDeletion deletion;
	private final java.time.Clock clock;

	MemberController(MemberService members, MemberSearch search, CustomFieldService customFields, MemberExport export,
			MemberDeletion deletion, java.time.Clock clock) {
		this.members = members;
		this.deletion = deletion;
		this.search = search;
		this.customFields = customFields;
		this.export = export;
		this.clock = clock;
	}

	/** The filtered list as CSV (same filters as the list). */
	@GetMapping("/api/members/export")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	ResponseEntity<byte[]> exportCsv(
			@RequestParam Map<String, String> params) {
		Filter filter = filter(params);
		String name = "mitglieder-" + java.time.LocalDate.now(clock) + ".csv";
		var body = new java.io.ByteArrayOutputStream();
		export.write(filter, body);
		return ResponseEntity.ok()
			.header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
			.contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
			.body(body.toByteArray());
	}

	/** Filters: {@code q}, {@code status} (ACTIVE, PASSIVE, LEFT, ALL), {@code groupId}, {@code functionId},
	 * {@code birthYear}, {@code householdId}, {@code missingEmail=true}, and {@code cf.<Feldname>=<Wert>} for custom
	 * fields. */
	@GetMapping("/api/members")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	List<MemberRow> list(@RequestParam Map<String, String> params) {
		return search.search(filter(params));
	}

	static Filter filter(Map<String, String> params) {
		Map<String, String> custom = new HashMap<>();
		params.forEach((k, v) -> {
			if (k.startsWith("cf.") && v != null && !v.isBlank()) {
				custom.put(k.substring(3), v.trim());
			}
		});
		return new Filter(params.get("q"), params.get("status"), uuid(params.get("groupId")),
				uuid(params.get("functionId")), params.get("birthYear") == null || params.get("birthYear").isBlank()
						? null : Integer.valueOf(params.get("birthYear")),
				uuid(params.get("householdId")), custom, Boolean.parseBoolean(params.get("missingEmail")));
	}

	@GetMapping("/api/members/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	MemberData get(@PathVariable UUID id) {
		return members.get(id);
	}

	@PostMapping("/api/members")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<MemberData> create(@RequestBody MemberData member) {
		return ResponseEntity.status(HttpStatus.CREATED).body(members.create(member));
	}

	@PutMapping("/api/members/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	MemberData update(@PathVariable UUID id, @RequestBody MemberData member) {
		return members.update(id, member);
	}

	/** Deletes the member, or anonymizes him if he has invoices. */
	@DeleteMapping("/api/members/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	MemberDeletion.Result delete(@PathVariable UUID id) {
		return deletion.delete(id);
	}

	@GetMapping("/api/custom-fields")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	List<CustomField> customFields() {
		return customFields.list();
	}

	record NewField(String name, String type, List<String> options) {
	}

	@PostMapping("/api/custom-fields")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<CustomField> createField(@RequestBody NewField field) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(customFields.create(field.name(), field.type(), field.options()));
	}

	@DeleteMapping("/api/custom-fields/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> deleteField(@PathVariable UUID id) {
		customFields.delete(id);
		return ResponseEntity.noContent().build();
	}

	private static UUID uuid(String value) {
		return value == null || value.isBlank() ? null : UUID.fromString(value);
	}

}
