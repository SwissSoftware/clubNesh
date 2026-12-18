package ch.clubnesh.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.PlatformDb;

/** Invitation and password reset links: hashed, single use, 24 hours (spec access-control). */
@Service
public class OneTimeTokenService {

	static final Duration VALIDITY = Duration.ofHours(24);

	public enum Purpose {
		INVITATION, PASSWORD_RESET
	}

	/** A token that may be used now. */
	public record ValidToken(UUID id, UUID userId, Purpose purpose, String email) {
	}

	private final PlatformDb db;
	private final Clock clock;

	OneTimeTokenService(PlatformDb db, Clock clock) {
		this.db = db;
		this.clock = clock;
	}

	public String issue(UUID userId, Purpose purpose) {
		String token = Tokens.newToken();
		OffsetDateTime now = now();
		db.jdbc().sql("""
				INSERT INTO one_time_token (user_id, purpose, token_hash, created_at, expires_at)
				VALUES (?, ?, ?, ?, ?)""")
			.params(userId, purpose.name(), Tokens.hash(token), now, now.plus(VALIDITY))
			.update();
		return token;
	}

	/**
	 * The token if it can be used; 404 if unknown or used, 410 if expired (the app then offers a new link).
	 */
	public ValidToken check(String token) {
		record Row(UUID id, UUID userId, String purpose, String email, OffsetDateTime expiresAt, OffsetDateTime usedAt) {
		}
		Row row = db.jdbc().sql("""
				SELECT t.id, t.user_id, t.purpose, u.email, t.expires_at, t.used_at
				FROM one_time_token t JOIN app_user u ON u.id = t.user_id WHERE t.token_hash = ?""")
			.param(Tokens.hash(token))
			.query(Row.class)
			.optional()
			.orElseThrow(() -> ApiException.notFound("token"));
		if (row.usedAt() != null) {
			throw ApiException.notFound("token");
		}
		if (!row.expiresAt().isAfter(now())) {
			throw ApiException.of(HttpStatus.GONE, "error.token.expired").with("renewable", true);
		}
		return new ValidToken(row.id(), row.userId(), Purpose.valueOf(row.purpose()), row.email());
	}

	/** Marks the token used; false if another request used it first. */
	public boolean markUsed(UUID tokenId) {
		return db.jdbc().sql("UPDATE one_time_token SET used_at = ? WHERE id = ? AND used_at IS NULL")
			.params(now(), tokenId)
			.update() == 1;
	}

	/** User and purpose of an expired, unused token, to send a new link. */
	public ValidToken expired(String token) {
		return db.jdbc().sql("""
				SELECT t.id, t.user_id, t.purpose, u.email FROM one_time_token t JOIN app_user u ON u.id = t.user_id
				WHERE t.token_hash = ? AND t.used_at IS NULL AND t.expires_at <= ?""")
			.params(Tokens.hash(token), now())
			.query((rs, n) -> new ValidToken(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
					Purpose.valueOf(rs.getString("purpose")), rs.getString("email")))
			.optional()
			.orElseThrow(() -> ApiException.notFound("token"));
	}

	private OffsetDateTime now() {
		return OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
	}

}
