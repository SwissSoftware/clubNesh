package ch.clubnesh.audit;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;

/** Task 2.8: a data export is logged with time, user and action; another club does not see the entry. */
class AuditLogTest extends IntegrationTest {

	@Test
	void exportIsLoggedAndOnlyVisibleToTheOwnClub() throws Exception {
		UUID a = createClub("verein-a");
		UUID b = createClub("verein-b");
		createUser("admin-a@example.ch", a, Role.ADMIN);
		createUser("admin-b@example.ch", b, Role.ADMIN);
		String adminA = login("admin-a@example.ch");
		String adminB = login("admin-b@example.ch");

		mvc.perform(as(post("/api/exports"), adminA, a)).andExpect(status().isAccepted());

		mvc.perform(as(get("/api/audit").param("action", "DATA_EXPORT"), adminA, a)).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].userEmail").value("admin-a@example.ch"))
			.andExpect(jsonPath("$[0].createdAt").exists());
		mvc.perform(as(get("/api/audit"), adminB, b)).andExpect(status().isOk())
			.andExpect(jsonPath("$[*].action", Matchers.not(Matchers.hasItem("DATA_EXPORT"))))
			.andExpect(jsonPath("$[*].userEmail", Matchers.everyItem(Matchers.is("admin-b@example.ch"))));
	}

}
