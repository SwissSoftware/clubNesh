package ch.clubnesh.auth;

/** Roles inside a club (spec access-control). A user may have several roles in the same club. */
public enum Role {
	ADMIN, TREASURER, TRAINER;

	public String authority() {
		return "ROLE_" + name();
	}
}
