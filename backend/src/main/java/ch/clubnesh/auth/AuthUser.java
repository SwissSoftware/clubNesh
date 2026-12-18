package ch.clubnesh.auth;

import java.util.Set;
import java.util.UUID;

/**
 * The authenticated user of a request. {@code clubId} and {@code roles} are set when the request names a club in
 * {@code X-Club-Id} and the user has a role there.
 */
public record AuthUser(UUID userId, UUID sessionId, String email, boolean platformOperator, UUID clubId,
		Set<Role> roles) {

	public AuthUser inClub(UUID club, Set<Role> clubRoles) {
		return new AuthUser(userId, sessionId, email, platformOperator, club, Set.copyOf(clubRoles));
	}

	public boolean has(Role role) {
		return roles.contains(role);
	}

}
