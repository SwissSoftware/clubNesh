package ch.clubnesh.club;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/** Task 2.4: the platform operator creates clubs (unique code, admin invitation) and deletes them (cascade). */
class PlatformClubTest extends IntegrationTest {

	String operator;

	@BeforeEach
	void operator() throws Exception {
		createPlatformOperator("betrieb@clubnesh.ch");
		operator = login("betrieb@clubnesh.ch");
	}

	@Test
	void newClubWithAdminInvitation() throws Exception {
		String body = mvc.perform(as(post("/api/platform/clubs"), operator, null).contentType(MediaType.APPLICATION_JSON)
			.content(json("name", "FC Muster", "code", "fcmuster", "adminEmail", "praesident@example.ch")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.code").value("fcmuster"))
			.andReturn().getResponse().getContentAsString();
		UUID club = UUID.fromString(JsonPath.read(body, "$.id"));

		var mail = deliverMails().getFirst();
		assertThat(mail.to()).isEqualTo("praesident@example.ch");
		assertThat(mail.subject()).isEqualTo("FC Muster: Einladung zu ClubNesh");
		assertThat(mail.body()).contains("/#/token/");

		// The club exists without data; the admin has the admin role there.
		assertThat(superuser().sql("SELECT role FROM user_club_role WHERE club_id = ?").param(club).query(String.class)
			.list()).containsExactly("ADMIN");
		assertThat(superuser().sql("SELECT action FROM audit_event WHERE club_id = ?").param(club).query(String.class)
			.list()).containsExactly("CLUB_CREATED");
		mvc.perform(as(get("/api/platform/clubs"), operator, null)).andExpect(status().isOk())
			.andExpect(jsonPath("$[0].name").value("FC Muster"));
	}

	@Test
	void codeAlreadyTaken() throws Exception {
		createClub("fcmuster");
		mvc.perform(as(post("/api/platform/clubs"), operator, null).contentType(MediaType.APPLICATION_JSON)
			.content(json("name", "Anderer FC", "code", "FCMuster", "adminEmail", "a@example.ch")))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Das Kürzel fcmuster ist bereits vergeben."));
		assertThat(superuser().sql("SELECT count(*) FROM club").query(Long.class).single()).isOne();
		assertThat(deliverMails()).isEmpty();
	}

	@Test
	void invalidInput() throws Exception {
		mvc.perform(as(post("/api/platform/clubs"), operator, null).contentType(MediaType.APPLICATION_JSON)
			.content(json("name", "", "code", "FC Muster!", "adminEmail", "kein-mail")))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.name").exists())
			.andExpect(jsonPath("$.errors.code").exists())
			.andExpect(jsonPath("$.errors.adminEmail").exists());
	}

	@Test
	void onlyThePlatformOperator() throws Exception {
		UUID club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		String admin = login("admin@example.ch");
		mvc.perform(as(get("/api/platform/clubs"), admin, club)).andExpect(status().isForbidden());
		mvc.perform(as(delete("/api/platform/clubs/" + club).param("confirm", "fcmuster"), admin, club))
			.andExpect(status().isForbidden());
	}

	@Test
	void deletingClubALeavesClubBUnchanged() throws Exception {
		UUID a = createClub("verein-a");
		UUID b = createClub("verein-b");
		for (UUID club : new UUID[] { a, b }) {
			createUser("admin-" + club + "@example.ch", club, Role.ADMIN);
			superuser().sql("INSERT INTO club_counter (club_id, name, next_value) VALUES (?, 'invoice', 1100)").param(club)
				.update();
			superuser().sql("""
					INSERT INTO audit_event (club_id, action, created_at) VALUES (?, 'TEST', now())""").param(club).update();
			superuser().sql("""
					INSERT INTO mail_outbox (club_id, kind, recipient, subject, body, next_attempt_at, created_at)
					VALUES (?, 'TEST', 'x@example.ch', 's', 'b', now(), now())""").param(club).update();
		}
		String before = snapshot(b);

		// Wrong confirmation: nothing happens.
		mvc.perform(as(delete("/api/platform/clubs/" + a).param("confirm", "verein-b"), operator, null))
			.andExpect(status().isBadRequest());
		mvc.perform(as(delete("/api/platform/clubs/" + a).param("confirm", "verein-a"), operator, null))
			.andExpect(status().isNoContent());

		assertThat(snapshot(a)).isEqualTo("club=0 roles=0 counters=0 audit=0 mails=0");
		assertThat(snapshot(b)).isEqualTo(before).isEqualTo("club=1 roles=1 counters=1 audit=1 mails=1");
		mvc.perform(as(delete("/api/platform/clubs/" + a).param("confirm", "verein-a"), operator, null))
			.andExpect(status().isNotFound());
	}

	@Test
	void platformRoleCannotDeleteDirectly() {
		UUID a = createClub("verein-a");
		org.assertj.core.api.Assertions
			.assertThatThrownBy(() -> platformDb.jdbc().sql("DELETE FROM club WHERE id = ?").param(a).update())
			.rootCause()
			.hasMessageContaining("permission denied");
	}

	private String snapshot(UUID club) {
		return superuser().sql("""
				SELECT 'club=' || (SELECT count(*) FROM club WHERE id = :c)
				    || ' roles=' || (SELECT count(*) FROM user_club_role WHERE club_id = :c)
				    || ' counters=' || (SELECT count(*) FROM club_counter WHERE club_id = :c)
				    || ' audit=' || (SELECT count(*) FROM audit_event WHERE club_id = :c)
				    || ' mails=' || (SELECT count(*) FROM mail_outbox WHERE club_id = :c)""")
			.param("c", club)
			.query(String.class)
			.single();
	}

}
