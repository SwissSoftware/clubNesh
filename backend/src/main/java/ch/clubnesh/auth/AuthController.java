package ch.clubnesh.auth;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.common.PlatformDb;

/** Login, logout and the current user with his clubs (spec access-control). */
@RestController
@RequestMapping("/api")
class AuthController {

	private final LoginService logins;
	private final SessionService sessions;
	private final PlatformDb db;

	AuthController(LoginService logins, SessionService sessions, PlatformDb db) {
		this.logins = logins;
		this.sessions = sessions;
		this.db = db;
	}

	record LoginRequest(String email, String password) {
	}

	record ClubAccess(UUID id, String code, String name, List<Role> roles) {
	}

	record Me(UUID id, String email, String displayName, boolean platformOperator, List<ClubAccess> clubs,
			UUID activeClubId, List<Role> roles) {
	}

	record LoginResponse(String token, Me user) {
	}

	@PostMapping("/auth/login")
	LoginResponse login(@RequestBody LoginRequest request) {
		var result = logins.login(request.email(), request.password());
		return loginResponse(result.userId(), result.token());
	}

	LoginResponse loginResponse(UUID userId, String token) {
		return new LoginResponse(token, me(userId, null, List.of()));
	}

	@PostMapping("/auth/logout")
	ResponseEntity<Void> logout() {
		sessions.revoke(CurrentUser.get().sessionId());
		return ResponseEntity.noContent().build();
	}

	/** The user, the clubs he may choose, and his roles in the club of {@code X-Club-Id} if given. */
	@GetMapping("/me")
	Me me() {
		AuthUser user = CurrentUser.get();
		return me(user.userId(), user.clubId(), user.roles().stream().sorted().toList());
	}

	private Me me(UUID userId, UUID activeClub, List<Role> roles) {
		var rows = db.jdbc().sql("""
				SELECT c.id, c.code, c.name, r.role
				FROM user_club_role r JOIN club c ON c.id = r.club_id
				WHERE r.user_id = ? ORDER BY c.name, c.id, r.role""")
			.param(userId)
			.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
					Role.valueOf(rs.getString("role")) })
			.list();
		var clubs = new java.util.LinkedHashMap<UUID, ClubAccess>();
		for (Object[] r : rows) {
			UUID id = (UUID) r[0];
			var existing = clubs.get(id);
			var list = new java.util.ArrayList<Role>(existing == null ? List.of() : existing.roles());
			list.add((Role) r[3]);
			clubs.put(id, new ClubAccess(id, (String) r[1], (String) r[2], List.copyOf(list)));
		}
		return db.jdbc()
			.sql("SELECT email, display_name, platform_operator FROM app_user WHERE id = ?")
			.param(userId)
			.query((rs, n) -> new Me(userId, rs.getString("email"), rs.getString("display_name"),
					rs.getBoolean("platform_operator"), List.copyOf(clubs.values()), activeClub, roles))
			.single();
	}

}
