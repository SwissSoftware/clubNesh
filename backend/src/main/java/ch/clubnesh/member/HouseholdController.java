package ch.clubnesh.member;

import java.util.List;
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
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.member.HouseholdService.Overview;

/** Household overview with suggestions and notices; the admin decides, the treasurer reads. */
@RestController
@RequestMapping("/api/households")
class HouseholdController {

	private final HouseholdService households;

	HouseholdController(HouseholdService households) {
		this.households = households;
	}

	record MemberRef(UUID memberId) {
	}

	record NewHousehold(List<UUID> memberIds) {
	}

	@GetMapping
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	Overview overview() {
		return households.overview();
	}

	@PostMapping
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Overview> create(@RequestBody NewHousehold body) {
		households.create(body.memberIds());
		return ResponseEntity.status(HttpStatus.CREATED).body(households.overview());
	}

	@PostMapping("/detect")
	@PreAuthorize("hasRole('ADMIN')")
	Overview detect() {
		households.detect(java.util.Set.of());
		return households.overview();
	}

	@PostMapping("/suggestions/{id}/confirm")
	@PreAuthorize("hasRole('ADMIN')")
	Overview confirm(@PathVariable UUID id) {
		households.confirmSuggestion(id);
		return households.overview();
	}

	@PostMapping("/suggestions/{id}/reject")
	@PreAuthorize("hasRole('ADMIN')")
	Overview reject(@PathVariable UUID id) {
		households.rejectSuggestion(id);
		return households.overview();
	}

	@PostMapping("/{id}/members")
	@PreAuthorize("hasRole('ADMIN')")
	Overview add(@PathVariable UUID id, @RequestBody MemberRef body) {
		households.addManually(id, body.memberId());
		return households.overview();
	}

	@DeleteMapping("/{id}/members/{memberId}")
	@PreAuthorize("hasRole('ADMIN')")
	Overview separate(@PathVariable UUID id, @PathVariable UUID memberId) {
		households.separate(id, memberId);
		return households.overview();
	}

	@PutMapping("/{id}/recipient")
	@PreAuthorize("hasRole('ADMIN')")
	Overview recipient(@PathVariable UUID id, @RequestBody MemberRef body) {
		households.setRecipient(id, body.memberId());
		return households.overview();
	}

	@DeleteMapping("/notices/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> dismiss(@PathVariable UUID id) {
		households.dismissNotice(id);
		return ResponseEntity.noContent().build();
	}

}
