package ch.clubnesh.auth;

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
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.auth.UserManagementService.ClubUser;

/** Only the club admin manages users and roles (spec access-control). */
@RestController
@RequestMapping("/api/users")
@PreAuthorize("hasRole('ADMIN')")
class UserManagementController {

	private final UserManagementService users;

	UserManagementController(UserManagementService users) {
		this.users = users;
	}

	record Invitation(String email, String displayName, Set<Role> roles) {
	}

	record Roles(Set<Role> roles) {
	}

	@GetMapping
	List<ClubUser> list() {
		return users.list();
	}

	@PostMapping
	ResponseEntity<ClubUser> invite(@RequestBody Invitation invitation) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(users.invite(invitation.email(), invitation.displayName(), invitation.roles()));
	}

	@PutMapping("/{id}/roles")
	ClubUser setRoles(@PathVariable UUID id, @RequestBody Roles roles) {
		return users.setRoles(id, roles.roles());
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> remove(@PathVariable UUID id) {
		users.setRoles(id, Set.of());
		return ResponseEntity.noContent().build();
	}

}
