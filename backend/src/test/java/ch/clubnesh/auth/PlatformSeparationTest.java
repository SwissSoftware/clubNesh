package ch.clubnesh.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import ch.clubnesh.support.IntegrationTest;

/** Task 3.6: the platform operator role gives no access to club data. */
class PlatformSeparationTest extends IntegrationTest {

	@Test
	void operatorWithoutClubRoleGets403() throws Exception {
		UUID club = createClub("verein");
		createPlatformOperator("betrieb@example.ch");
		String token = login("betrieb@example.ch");

		// With the club selected, and without a club.
		mvc.perform(as(get("/api/members"), token, club)).andExpect(status().isForbidden());
		mvc.perform(get("/api/members").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
		mvc.perform(as(get("/api/households"), token, club)).andExpect(status().isForbidden());
		// The platform API itself is open to him.
		mvc.perform(get("/api/platform/clubs").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
	}

	@Test
	void operatorWithAClubRoleSeesThatClubOnly() throws Exception {
		UUID own = createClub("eigener");
		UUID other = createClub("fremder");
		UUID operator = createPlatformOperator("betrieb@example.ch");
		grant(operator, own, Role.ADMIN);
		String token = login("betrieb@example.ch");

		mvc.perform(as(get("/api/members"), token, own)).andExpect(status().isOk());
		mvc.perform(as(get("/api/members"), token, other)).andExpect(status().isForbidden());
	}

}
