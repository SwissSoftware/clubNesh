package ch.clubnesh.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import ch.clubnesh.support.IntegrationTest;

/** Task 3.5: invite users, give and take roles, the last admin stays, every change is logged. */
class UserManagementTest extends IntegrationTest {

	UUID club;
	UUID adminId;
	String admin;

	@BeforeEach
	void clubWithAdmin() throws Exception {
		club = createClub("fcmuster");
		adminId = createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void inviteNewUser() throws Exception {
		mvc.perform(as(post("/api/users"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"Kassier@Example.ch\",\"displayName\":\"Kim Kassier\",\"roles\":[\"TREASURER\"]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.email").value("kassier@example.ch"))
			.andExpect(jsonPath("$.invitationPending").value(true))
			.andExpect(jsonPath("$.roles[0]").value("TREASURER"));

		var mail = deliverMails().getFirst();
		assertThat(mail.to()).isEqualTo("kassier@example.ch");
		assertThat(mail.body()).contains("Verein fcmuster", "/#/token/");

		mvc.perform(as(get("/api/users"), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2));
		assertThat(auditActions()).contains("USER_INVITED");
	}

	@Test
	void inviteExistingAccountFromAnotherClub() throws Exception {
		UUID other = createClub("anderer");
		createUser("trainer@example.ch", other, Role.TRAINER);

		mvc.perform(as(post("/api/users"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"trainer@example.ch\",\"roles\":[\"TRAINER\"]}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.invitationPending").value(false));

		var mail = deliverMails().getFirst();
		assertThat(mail.body()).contains("bestehenden Konto").doesNotContain("/#/token/");
	}

	@Test
	void giveAndTakeRoles() throws Exception {
		UUID kim = createUser("kim@example.ch", club, Role.TRAINER);
		String kimToken = login("kim@example.ch");
		mvc.perform(as(get("/api/audit"), kimToken, club)).andExpect(status().isForbidden());

		mvc.perform(as(put("/api/users/" + kim + "/roles"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":[\"TRAINER\",\"ADMIN\"]}")).andExpect(status().isOk())
			.andExpect(jsonPath("$.roles.length()").value(2));

		// Effective from the next request.
		mvc.perform(as(get("/api/audit"), kimToken, club)).andExpect(status().isOk());

		mvc.perform(as(delete("/api/users/" + kim), admin, club)).andExpect(status().isNoContent());
		mvc.perform(as(get("/api/me"), kimToken, club)).andExpect(status().isForbidden());
		assertThat(auditActions()).contains("ROLES_CHANGED", "USER_REMOVED");
	}

	@Test
	void lastAdminKeepsTheAdminRole() throws Exception {
		mvc.perform(as(put("/api/users/" + adminId + "/roles"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":[\"TRAINER\"]}"))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Der letzte Vereinsadmin kann die Admin-Rolle nicht verlieren."));
		mvc.perform(as(delete("/api/users/" + adminId), admin, club)).andExpect(status().isConflict());

		// With a second admin it works.
		createUser("zweit@example.ch", club, Role.ADMIN);
		mvc.perform(as(put("/api/users/" + adminId + "/roles"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":[\"TRAINER\"]}")).andExpect(status().isOk());
	}

	@Test
	void onlyAdminsManageUsers() throws Exception {
		createUser("kim@example.ch", club, Role.TREASURER, Role.TRAINER);
		String kim = login("kim@example.ch");

		mvc.perform(as(get("/api/users"), kim, club)).andExpect(status().isForbidden());
		mvc.perform(as(post("/api/users"), kim, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"x@example.ch\",\"roles\":[\"ADMIN\"]}")).andExpect(status().isForbidden());
		mvc.perform(as(put("/api/users/" + adminId + "/roles"), kim, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":[]}")).andExpect(status().isForbidden());
	}

	@Test
	void adminOfAnotherClubSeesNeitherUsersNorTheirIds() throws Exception {
		UUID other = createClub("anderer");
		createUser("fremd@example.ch", other, Role.ADMIN);
		String fremd = login("fremd@example.ch");

		mvc.perform(as(get("/api/users"), fremd, other)).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].email").value("fremd@example.ch"));
		mvc.perform(as(put("/api/users/" + adminId + "/roles"), fremd, other).contentType(MediaType.APPLICATION_JSON)
			.content("{\"roles\":[\"TRAINER\"]}")).andExpect(status().isNotFound());
	}

	@Test
	void loginIsLoggedInTheClub() throws Exception {
		assertThat(auditActions()).contains("LOGIN");
	}

	private java.util.List<String> auditActions() {
		return superuser().sql("SELECT action FROM audit_event WHERE club_id = ? ORDER BY created_at").param(club)
			.query(String.class).list();
	}

}
