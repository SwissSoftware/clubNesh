package ch.clubnesh.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import ch.clubnesh.common.ApiException;

/** Task 3.1: Argon2id hashes and minimum password length. */
class PasswordServiceTest {

	private final PasswordService passwords = new PasswordService();

	@Test
	void hashIsArgon2idAndVerifies() {
		String hash = passwords.hashNew("Sicheres-Passwort-1");
		assertThat(hash).startsWith("$argon2id$").doesNotContain("Sicheres-Passwort-1");
		assertThat(passwords.matches("Sicheres-Passwort-1", hash)).isTrue();
		assertThat(passwords.matches("Sicheres-Passwort-2", hash)).isFalse();
		// Salted: the same password gives a different hash each time.
		assertThat(passwords.hashNew("Sicheres-Passwort-1")).isNotEqualTo(hash);
	}

	@Test
	void passwordNeedsAtLeastTenCharacters() {
		assertThatThrownBy(() -> passwords.hashNew("123456789")).isInstanceOf(ApiException.class)
			.satisfies(e -> assertThat(((ApiException) e).fieldErrors()).containsKey("password"));
		assertThat(passwords.hashNew("1234567890")).startsWith("$argon2id$");
		assertThatThrownBy(() -> passwords.hashNew(null)).isInstanceOf(ApiException.class);
	}

	@Test
	void missingHashNeverMatches() {
		assertThat(passwords.matches("irgendwas-lang", null)).isFalse();
		assertThat(passwords.matches(null, passwords.dummyHash())).isFalse();
	}

}
