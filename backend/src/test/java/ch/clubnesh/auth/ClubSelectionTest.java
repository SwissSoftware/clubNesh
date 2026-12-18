package ch.clubnesh.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.clubnesh.support.IntegrationTest;

/** Task 3.4: X-Club-Id selects the club, only with a role there; /api/me lists the clubs and current roles. */
class ClubSelectionTest extends IntegrationTest {

	@Test
	void userWithRolesInTwoClubs() throws Exception {
		UUID a = createClub("verein-a");
		UUID b = createClub("verein-b");
		createUser("trainer@example.ch", a, Role.TRAINER);
		grant(superuser().sql("SELECT id FROM app_user").query(UUID.class).single(), b, Role.ADMIN);
		grant(superuser().sql("SELECT id FROM app_user").query(UUID.class).single(), b, Role.TREASURER);
		String token = login("trainer@example.ch");

		// Without a club: the list of clubs to choose from, no roles yet.
		mvc.perform(as(get("/api/me"), token, null)).andExpect(status().isOk())
			.andExpect(jsonPath("$.clubs.length()").value(2))
			.andExpect(jsonPath("$.clubs[0].code").value("verein-a"))
			.andExpect(jsonPath("$.clubs[0].roles[0]").value("TRAINER"))
			.andExpect(jsonPath("$.clubs[1].roles.length()").value(2))
			.andExpect(jsonPath("$.activeClubId").doesNotExist())
			.andExpect(jsonPath("$.roles.length()").value(0));

		mvc.perform(as(get("/api/me"), token, a)).andExpect(status().isOk())
			.andExpect(jsonPath("$.activeClubId").value(a.toString()))
			.andExpect(jsonPath("$.roles.length()").value(1))
			.andExpect(jsonPath("$.roles[0]").value("TRAINER"));

		// Switching the club is just another header value.
		mvc.perform(as(get("/api/me"), token, b)).andExpect(status().isOk())
			.andExpect(jsonPath("$.activeClubId").value(b.toString()))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
			.andExpect(jsonPath("$.roles[1]").value("TREASURER"));
	}

	@Test
	void clubWithoutRoleIs403() throws Exception {
		UUID a = createClub("verein-a");
		UUID other = createClub("verein-c");
		createUser("trainer@example.ch", a, Role.TRAINER);
		String token = login("trainer@example.ch");

		mvc.perform(as(get("/api/me"), token, other)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.detail").value("Sie haben in diesem Verein keine Rolle."));
		mvc.perform(as(get("/api/me"), token, UUID.randomUUID())).andExpect(status().isForbidden());
		mvc.perform(get("/api/me").header("Authorization", "Bearer " + token).header("X-Club-Id", "kein-uuid"))
			.andExpect(status().isForbidden());
	}

	@Test
	void revokedRoleTakesEffectOnTheNextRequest() throws Exception {
		UUID a = createClub("verein-a");
		createUser("trainer@example.ch", a, Role.TRAINER);
		String token = login("trainer@example.ch");
		mvc.perform(as(get("/api/me"), token, a)).andExpect(status().isOk());

		superuser().sql("DELETE FROM user_club_role").update();

		mvc.perform(as(get("/api/me"), token, a)).andExpect(status().isForbidden());
	}

}
