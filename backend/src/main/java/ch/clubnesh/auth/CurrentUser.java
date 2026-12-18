package ch.clubnesh.auth;

import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the {@link AuthUser} of the current request. */
public final class CurrentUser {

	private CurrentUser() {
	}

	public static AuthUser get() {
		var auth = SecurityContextHolder.getContext().getAuthentication();
		if (auth != null && auth.getPrincipal() instanceof AuthUser user) {
			return user;
		}
		throw new IllegalStateException("No authenticated user");
	}

}
