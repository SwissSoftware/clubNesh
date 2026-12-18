package ch.clubnesh.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import ch.clubnesh.support.IntegrationTest;

/** Task 3.2: login, same message for unknown e-mail, lock after 10 failures, logout, sliding expiry. */
class LoginTest extends IntegrationTest {

	@Test
	void successfulLogin() throws Exception {
		var club = createClub("fcmuster");
		createUser("anna@example.ch", club, Role.ADMIN);

		loginWith("Anna@Example.ch ", PASSWORD).andExpect(status().isOk())
			.andExpect(jsonPath("$.token").isString())
			.andExpect(jsonPath("$.user.email").value("anna@example.ch"))
			.andExpect(jsonPath("$.user.clubs[0].code").value("fcmuster"))
			.andExpect(jsonPath("$.user.clubs[0].roles[0]").value("ADMIN"));

		String token = login("anna@example.ch");
		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isOk());
		// Only the hash of the token is stored.
		assertThat(superuser().sql("SELECT count(*) FROM session WHERE token_hash = ?")
			.param(Tokens.hash(token)).query(Long.class).single()).isOne();
		assertThat(superuser().sql("SELECT count(*) FROM session WHERE encode(token_hash, 'escape') LIKE ?")
			.param("%" + token + "%").query(Long.class).single()).isZero();
	}

	@Test
	void unknownEmailAndWrongPasswordGetTheSameAnswer() throws Exception {
		createUser("anna@example.ch", null);

		String wrongPassword = loginWith("anna@example.ch", "falsches-passwort").andExpect(status().isUnauthorized())
			.andReturn().getResponse().getContentAsString();
		String unknownEmail = loginWith("niemand@example.ch", "falsches-passwort").andExpect(status().isUnauthorized())
			.andReturn().getResponse().getContentAsString();

		assertThat(unknownEmail).isEqualTo(wrongPassword).contains("E-Mail oder Passwort ist falsch.");
	}

	@Test
	void tenFailuresLockTheEmailFor15Minutes() throws Exception {
		createUser("anna@example.ch", null);
		for (int i = 0; i < 10; i++) {
			loginWith("anna@example.ch", "falsch-" + i + "-xxxxxx").andExpect(status().isUnauthorized());
			clock.advance(Duration.ofSeconds(30));
		}

		// Locked, even with the right password; other e-mails are not affected.
		loginWith("anna@example.ch", PASSWORD).andExpect(status().isTooManyRequests());
		createUser("beat@example.ch", null);
		loginWith("beat@example.ch", PASSWORD).andExpect(status().isOk());

		clock.advance(Duration.ofMinutes(15));
		loginWith("anna@example.ch", PASSWORD).andExpect(status().isOk());
	}

	@Test
	void logoutEndsTheSession() throws Exception {
		createUser("anna@example.ch", null);
		String token = login("anna@example.ch");

		mvc.perform(as(post("/api/auth/logout"), token, null)).andExpect(status().isNoContent());

		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isUnauthorized());
	}

	@Test
	void sessionExpiresAfter30DaysWithoutUse() throws Exception {
		createUser("anna@example.ch", null);
		String token = login("anna@example.ch");

		// Each use extends the session.
		clock.advance(Duration.ofDays(29));
		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isOk());
		clock.advance(Duration.ofDays(29));
		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isOk());

		clock.advance(Duration.ofDays(30).plusMinutes(1));
		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isUnauthorized());
	}

	@Test
	void withoutTokenTheApiAnswers401() throws Exception {
		mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
		mvc.perform(as(get("/api/me"), "kein-gueltiges-token", null)).andExpect(status().isUnauthorized());
	}

	private ResultActions loginWith(String email, String password) throws Exception {
		return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json("email", email, "password", password)));
	}

}
