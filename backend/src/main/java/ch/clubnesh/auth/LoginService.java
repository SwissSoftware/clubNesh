package ch.clubnesh.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ch.clubnesh.audit.Audit;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.PlatformDb;

/**
 * Login with e-mail and password (spec access-control). Unknown e-mail and wrong password give the same answer, and
 * 10 failures for an e-mail within 15 minutes lock further attempts for that e-mail.
 */
@Service
public class LoginService {

	static final int MAX_FAILURES = 10;
	static final Duration WINDOW = Duration.ofMinutes(15);

	private final PlatformDb db;
	private final PasswordService passwords;
	private final SessionService sessions;
	private final Clock clock;
	private final Audit audit;

	LoginService(PlatformDb db, PasswordService passwords, SessionService sessions, Clock clock, Audit audit) {
		this.audit = audit;
		this.db = db;
		this.passwords = passwords;
		this.sessions = sessions;
		this.clock = clock;
	}

	public record LoginResult(UUID userId, String token) {
	}

	public LoginResult login(String rawEmail, String password) {
		String email = normalize(rawEmail);
		OffsetDateTime now = OffsetDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);
		long failures = db.jdbc()
			.sql("SELECT count(*) FROM login_attempt WHERE email = ? AND attempted_at > ?")
			.params(email, now.minus(WINDOW))
			.query(Long.class)
			.single();
		if (failures >= MAX_FAILURES) {
			throw ApiException.of(HttpStatus.TOO_MANY_REQUESTS, "error.login.locked");
		}
		var user = db.jdbc()
			.sql("SELECT id, password_hash FROM app_user WHERE email = ?")
			.param(email)
			.query((rs, n) -> new Object[] { rs.getObject("id", UUID.class), rs.getString("password_hash") })
			.optional();
		String hash = user.map(u -> (String) u[1]).orElse(null);
		// Compare against a dummy hash for unknown users, so the answer time does not reveal the e-mail.
		boolean ok = passwords.matches(password, hash != null ? hash : passwords.dummyHash()) && hash != null;
		if (!ok) {
			db.jdbc().sql("INSERT INTO login_attempt (email, attempted_at) VALUES (?, ?)").params(email, now).update();
			throw ApiException.of(HttpStatus.UNAUTHORIZED, "error.login.invalid");
		}
		db.jdbc().sql("DELETE FROM login_attempt WHERE email = ?").param(email).update();
		UUID userId = (UUID) user.get()[0];
		db.jdbc().sql("SELECT DISTINCT club_id FROM user_club_role WHERE user_id = ?")
			.param(userId)
			.query(UUID.class)
			.list()
			.forEach(club -> audit.recordPlatform(club, userId, email, Audit.LOGIN, null, null));
		return new LoginResult(userId, sessions.start(userId));
	}

	static String normalize(String email) {
		return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
	}

}
