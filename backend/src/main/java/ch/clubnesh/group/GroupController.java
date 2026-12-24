package ch.clubnesh.group;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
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

import ch.clubnesh.group.GroupService.Function;
import ch.clubnesh.group.GroupService.Group;
import ch.clubnesh.group.GroupService.GroupDetail;
import ch.clubnesh.group.GroupService.GroupInput;

/** Groups, functions, memberships and trainers. Group-specific endpoints check {@link GroupAccess}. */
@RestController
class GroupController {

	private final GroupService groups;

	GroupController(GroupService groups) {
		this.groups = groups;
	}

	@GetMapping("/api/groups")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	List<Group> list(@RequestParam(defaultValue = "false") boolean archived) {
		return groups.list(archived);
	}

	@GetMapping("/api/groups/{id}")
	@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
	GroupDetail get(@PathVariable UUID id,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		return groups.get(id, date);
	}

	@PostMapping("/api/groups")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Group> create(@RequestBody GroupInput input) {
		return ResponseEntity.status(HttpStatus.CREATED).body(groups.create(input));
	}

	@PutMapping("/api/groups/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	Group update(@PathVariable UUID id, @RequestBody GroupInput input) {
		return groups.update(id, input);
	}

	@PostMapping("/api/groups/{id}/archive")
	@PreAuthorize("hasRole('ADMIN')")
	Group archive(@PathVariable UUID id) {
		return groups.archive(id, true);
	}

	@PostMapping("/api/groups/{id}/unarchive")
	@PreAuthorize("hasRole('ADMIN')")
	Group unarchive(@PathVariable UUID id) {
		return groups.archive(id, false);
	}

	record NewMembership(UUID memberId, UUID functionId, LocalDate validFrom) {
	}

	record FunctionRef(UUID functionId) {
	}

	@PostMapping("/api/groups/{id}/members")
	@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
	ResponseEntity<MemberForTrainer> addMember(@PathVariable UUID id, @RequestBody NewMembership body) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(groups.addMember(id, body.memberId(), body.functionId(), body.validFrom()));
	}

	/** Creates a member and adds him to the group; 409 with {@code duplicate} if he may exist already. */
	@PostMapping("/api/groups/{id}/new-member")
	@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
	ResponseEntity<MemberForTrainer> createMember(@PathVariable UUID id, @RequestBody NewGroupMember body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(groups.createMember(id, body));
	}

	@PutMapping("/api/groups/{id}/members/{membershipId}")
	@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
	MemberForTrainer setFunction(@PathVariable UUID id, @PathVariable UUID membershipId, @RequestBody FunctionRef body) {
		return groups.setFunction(id, membershipId, body.functionId());
	}

	@DeleteMapping("/api/groups/{id}/members/{membershipId}")
	@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
	ResponseEntity<Void> removeMember(@PathVariable UUID id, @PathVariable UUID membershipId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
		groups.removeMember(id, membershipId, date);
		return ResponseEntity.noContent().build();
	}

	record UserRef(UUID userId) {
	}

	@PostMapping("/api/groups/{id}/trainers")
	@PreAuthorize("hasRole('ADMIN')")
	Group addTrainer(@PathVariable UUID id, @RequestBody UserRef body) {
		return groups.addTrainer(id, body.userId());
	}

	@DeleteMapping("/api/groups/{id}/trainers/{userId}")
	@PreAuthorize("hasRole('ADMIN')")
	Group removeTrainer(@PathVariable UUID id, @PathVariable UUID userId) {
		return groups.removeTrainer(id, userId);
	}

	record Invite(String email) {
	}

	@PostMapping("/api/members/{id}/invite-trainer")
	@PreAuthorize("hasRole('ADMIN')")
	List<Group> inviteLeader(@PathVariable UUID id, @RequestBody(required = false) Invite body) {
		return groups.inviteLeader(id, body == null ? null : body.email());
	}

	record FunctionInput(String name, boolean leader) {
	}

	@GetMapping("/api/functions")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	List<Function> functions() {
		return groups.functions();
	}

	@PostMapping("/api/functions")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Function> createFunction(@RequestBody FunctionInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(groups.createFunction(body.name(), body.leader()));
	}

	@PutMapping("/api/functions/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	Function updateFunction(@PathVariable UUID id, @RequestBody FunctionInput body) {
		return groups.updateFunction(id, body.name(), body.leader());
	}

	@DeleteMapping("/api/functions/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> deleteFunction(@PathVariable UUID id) {
		groups.deleteFunction(id);
		return ResponseEntity.noContent().build();
	}

}
