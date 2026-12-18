package ch.clubnesh.club;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.util.Random;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import ch.clubnesh.auth.Role;
import ch.clubnesh.support.IntegrationTest;
import ch.clubnesh.support.TestImages;

/** Task 2.5: name, address, contact, invoice texts and logo of the club. */
class ClubSettingsTest extends IntegrationTest {

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void adminMaintainsTheSettings() throws Exception {
		mvc.perform(as(put("/api/club/settings"), admin, club).contentType(MediaType.APPLICATION_JSON).content("""
				{"name":"FC Muster","street":"Hauptstrasse 5","postalCode":"4500","city":"Solothurn",
				 "contactEmail":"vorstand@fcmuster.ch","invoiceIntro":"Liebe Mitglieder","invoiceClosing":"Sportliche Grüsse"}"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("FC Muster"));

		mvc.perform(as(get("/api/club/settings"), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.street").value("Hauptstrasse 5"))
			.andExpect(jsonPath("$.contactEmail").value("vorstand@fcmuster.ch"))
			.andExpect(jsonPath("$.invoiceClosing").value("Sportliche Grüsse"))
			.andExpect(jsonPath("$.hasLogo").value(false));
	}

	@Test
	void onlyTheAdminChangesSettings() throws Exception {
		createUser("kassier@example.ch", club, Role.TREASURER);
		String treasurer = login("kassier@example.ch");
		mvc.perform(as(get("/api/club/settings"), treasurer, club)).andExpect(status().isOk());
		mvc.perform(as(put("/api/club/settings"), treasurer, club).contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Gekapert\"}")).andExpect(status().isForbidden());
	}

	@Test
	void changeLogo() throws Exception {
		byte[] first = TestImages.png();
		uploadLogo(first, "logo.png").andExpect(status().isNoContent());
		byte[] second = TestImages.image("jpg", 200, 80, Color.BLUE);
		uploadLogo(second, "neu.jpg").andExpect(status().isNoContent());

		// The stored logo is the new one (task 8.6 adds the check on the invoice PDF).
		mvc.perform(as(get("/api/club/logo"), admin, club)).andExpect(status().isOk())
			.andExpect(content().contentType("image/jpeg"))
			.andExpect(content().bytes(second));
		assertThat(superuser().sql("SELECT logo FROM club WHERE id = ?").param(club).query(byte[].class).single())
			.isEqualTo(second);
	}

	@Test
	void logoMustBeAnImageOfAtMost2Mb() throws Exception {
		uploadLogo("kein Bild".getBytes(), "logo.png").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.logo").value("Das Logo muss ein PNG- oder JPG-Bild sein."));
		byte[] gif = TestImages.image("gif", 10, 10, Color.GREEN);
		uploadLogo(gif, "logo.gif").andExpect(status().isBadRequest());

		byte[] big = new byte[2 * 1024 * 1024 + 1];
		new Random(1).nextBytes(big);
		System.arraycopy(TestImages.png(), 0, big, 0, 8);
		uploadLogo(big, "gross.png").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.logo").value("Das Logo darf höchstens 2 MB gross sein."));
		mvc.perform(as(get("/api/club/logo"), admin, club)).andExpect(status().isNotFound());
	}

	private ResultActions uploadLogo(byte[] bytes, String name) throws Exception {
		var file = new MockMultipartFile("file", name, "application/octet-stream", bytes);
		return mvc.perform(as(multipart(HttpMethod.PUT, "/api/club/logo").file(file), admin, club));
	}

}
