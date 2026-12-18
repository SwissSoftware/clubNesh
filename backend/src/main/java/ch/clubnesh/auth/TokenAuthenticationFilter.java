package ch.clubnesh.auth;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import ch.clubnesh.common.Problems;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.common.Texts;

/**
 * Resolves {@code Authorization: Bearer <token>} to a session and {@code X-Club-Id} to the active club (design
 * decision 3). The club is only accepted if the user has a role there; then its roles become authorities and the club
 * becomes the {@link TenantContext} of the request. A club without role is answered with 403.
 */
public class TokenAuthenticationFilter extends OncePerRequestFilter {

	public static final String CLUB_HEADER = "X-Club-Id";
	public static final String PLATFORM_AUTHORITY = "ROLE_PLATFORM";
	private static final String PREFIX = "Bearer ";

	private final SessionService sessions;
	private final Texts texts;

	TokenAuthenticationFilter(SessionService sessions, Texts texts) {
		this.sessions = sessions;
		this.texts = texts;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String header = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (header == null || !header.startsWith(PREFIX)) {
			chain.doFilter(request, response);
			return;
		}
		var user = sessions.resolve(header.substring(PREFIX.length()).trim()).orElse(null);
		if (user == null) {
			chain.doFilter(request, response);
			return;
		}
		String clubHeader = request.getHeader(CLUB_HEADER);
		if (clubHeader != null && !clubHeader.isBlank()) {
			UUID club = parse(clubHeader);
			Set<Role> roles = club == null ? Set.of() : sessions.rolesIn(user.userId(), club);
			if (roles.isEmpty()) {
				Problems.write(response, HttpStatus.FORBIDDEN, texts, "error.club.noRole");
				return;
			}
			user = user.inClub(club, roles);
		}
		var authorities = new ArrayList<GrantedAuthority>();
		authorities.add(new SimpleGrantedAuthority("ROLE_USER"));
		user.roles().forEach(r -> authorities.add(new SimpleGrantedAuthority(r.authority())));
		if (user.platformOperator()) {
			authorities.add(new SimpleGrantedAuthority(PLATFORM_AUTHORITY));
		}
		SecurityContextHolder.getContext()
			.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, authorities));
		if (user.clubId() != null) {
			TenantContext.set(user.clubId());
		}
		try {
			chain.doFilter(request, response);
		}
		finally {
			TenantContext.clear();
		}
	}

	private static UUID parse(String value) {
		try {
			return UUID.fromString(value.trim());
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

}
