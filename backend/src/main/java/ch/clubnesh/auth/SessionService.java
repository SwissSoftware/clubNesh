package ch.clubnesh.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import ch.clubnesh.common.PlatformDb;

/**
 * Opaque session tokens (design decision 3): valid until 30 days without use, revocable. Runs on the platform
 * connections, because the session is checked before a club is known.
 */
@Service
public class SessionService {

	static final Duration IDLE_TIMEOUT = Duration.ofDays(30);

	/** last_used_at is only written when older than this, to avoid a write on every request. */
	private static final Duration TOUCH_INTERVAL = Duration.ofMinutes(1);

	private final PlatformDb db;
	private final Clock clock;

	SessionService(PlatformDb db, Clock clock) {
		this.db = db;
		this.clock = clock;
	}

	/** Starts a session and returns its token; the token itself is never stored. */
	public String start(UUID userId) {
		String token = Tokens.newToken();
		OffsetDateTime now = now();
		db.jdbc()
			.sql("INSERT INTO session (user_id, token_hash, created_at, last_used_at) VALUES (?, ?, ?, ?)")
			.params(userId, Tokens.hash(token), now, now)
			.update();
		return token;
	}

	/** The user of a valid token, without club; extends the session (sliding expiry). */
	public Optional<AuthUser> resolve(String token) {
		OffsetDateTime now = now();
		return db.jdbc().sql("""
				SELECT s.id, s.last_used_at, u.id AS user_id, u.email, u.platform_operator
				FROM session s JOIN app_user u ON u.id = s.user_id
				WHERE s.token_hash = ? AND s.revoked_at IS NULL AND s.last_used_at > ?""")
			.params(Tokens.hash(token), now.minus(IDLE_TIMEOUT))
			.query((rs, n) -> {
				UUID sessionId = rs.getObject("id", UUID.class);
				if (rs.getObject("last_used_at", OffsetDateTime.class).isBefore(now.minus(TOUCH_INTERVAL))) {
					db.jdbc().sql("UPDATE session SET last_used_at = ? WHERE id = ?").params(now, sessionId).update();
				}
				return new AuthUser(rs.getObject("user_id", UUID.class), sessionId, rs.getString("email"),
						rs.getBoolean("platform_operator"), null, Set.of());
			})
			.optional();
	}

	public void revoke(UUID sessionId) {
		db.jdbc().sql("UPDATE session SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL")
			.params(now(), sessionId)
			.update();
	}

	/** Roles of the user in a club; empty if none. */
	public Set<Role> rolesIn(UUID userId, UUID clubId) {
		var roles = EnumSet.noneOf(Role.class);
		db.jdbc().sql("SELECT role FROM user_club_role WHERE user_id = ? AND club_id = ?")
			.params(userId, clubId)
			.query(String.class)
			.list()
			.forEach(r -> roles.add(Role.valueOf(r)));
		return roles;
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
