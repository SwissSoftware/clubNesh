package ch.clubnesh.auth;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Component;

import ch.clubnesh.common.ApiException;

/** Argon2id password hashes (design decision 3) and the minimum length of 10 characters (spec access-control). */
@Component
public class PasswordService {

	public static final int MIN_LENGTH = 10;

	private final Argon2PasswordEncoder encoder = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

	/** Hash of a new password; rejects passwords shorter than {@link #MIN_LENGTH}. */
	public String hashNew(String password) {
		if (password == null || password.codePointCount(0, password.length()) < MIN_LENGTH) {
			throw ApiException.validation("password", "error.password.tooShort", MIN_LENGTH);
		}
		return encoder.encode(password);
	}

	public boolean matches(String password, String hash) {
		return password != null && hash != null && encoder.matches(password, hash);
	}

	/** A hash to compare against when the user does not exist, so both cases take the same time. */
	String dummyHash() {
		return DUMMY;
	}

	private static final String DUMMY = new Argon2PasswordEncoder(16, 32, 1, 1 << 14, 2).encode("dummy-password-x");

}
