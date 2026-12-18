package ch.clubnesh.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.mail.OutgoingMail;
import ch.clubnesh.support.IntegrationTest;

/** Task 3.3: invitation and reset links (24 h, single use) and the mail outbox. */
class InvitationAndResetTest extends IntegrationTest {

	private static final Pattern LINK = Pattern.compile("/#/token/([A-Za-z0-9_-]+)");

	@Autowired
	AccountMails accountMails;

	@Test
	void acceptInvitation() throws Exception {
		UUID club = createClub("fcmuster");
		UUID user = accountMails.findOrCreateUser("Neu@Example.ch", "Neue Trainerin");
		grant(user, club, Role.TRAINER);
		accountMails.invite(user, club, "FC Muster");

		var mail = deliverMails().getFirst();
		assertThat(mail.to()).isEqualTo("neu@example.ch");
		assertThat(mail.subject()).isEqualTo("FC Muster: Einladung zu ClubNesh");
		String token = token(mail.body());

		mvc.perform(get("/api/auth/tokens/" + token)).andExpect(status().isOk())
			.andExpect(jsonPath("$.purpose").value("INVITATION"))
			.andExpect(jsonPath("$.email").value("neu@example.ch"));
		String body = setPassword(token, "Mein-neues-Passwort").andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();

		// Account active and logged in.
		String session = JsonPath.read(body, "$.token");
		mvc.perform(as(get("/api/me"), session, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.roles[0]").value("TRAINER"));
		mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json("email", "neu@example.ch", "password", "Mein-neues-Passwort"))).andExpect(status().isOk());
	}

	@Test
	void shortPasswordIsRejectedAndTheLinkStaysUsable() throws Exception {
		UUID user = accountMails.findOrCreateUser("neu@example.ch", null);
		accountMails.invite(user, null, "FC Muster");
		String token = token(deliverMails().getFirst().body());

		setPassword(token, "kurz").andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").value("Das Passwort muss mindestens 10 Zeichen lang sein."));
		setPassword(token, "Lang-genug-123").andExpect(status().isOk());
	}

	@Test
	void expiredLinkOffersANewOne() throws Exception {
		createUser("anna@example.ch", null);
		mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
			.content(json("email", "anna@example.ch"))).andExpect(status().isAccepted());
		String token = token(deliverMails().getFirst().body());

		clock.advance(Duration.ofHours(24).plusMinutes(1));
		mvc.perform(get("/api/auth/tokens/" + token)).andExpect(status().isGone())
			.andExpect(jsonPath("$.detail").value("Dieser Link ist abgelaufen. Sie können einen neuen Link anfordern."))
			.andExpect(jsonPath("$.renewable").value(true));
		setPassword(token, "Neues-Passwort-123").andExpect(status().isGone());

		mvc.perform(post("/api/auth/tokens/" + token + "/renew")).andExpect(status().isAccepted());
		var mails = deliverMails();
		assertThat(mails).hasSize(2);
		setPassword(token(mails.get(1).body()), "Neues-Passwort-123").andExpect(status().isOk());
	}

	@Test
	void linkWorksOnlyOnce() throws Exception {
		createUser("anna@example.ch", null);
		accountMails.requestPasswordReset("anna@example.ch");
		String token = token(deliverMails().getFirst().body());

		setPassword(token, "Neues-Passwort-123").andExpect(status().isOk());
		setPassword(token, "Noch-ein-Passwort-1").andExpect(status().isNotFound());
		mvc.perform(get("/api/auth/tokens/" + token)).andExpect(status().isNotFound());
	}

	@Test
	void resetForUnknownEmailRevealsNothing() throws Exception {
		mvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
			.content(json("email", "niemand@example.ch"))).andExpect(status().isAccepted());
		assertThat(deliverMails()).isEmpty();
	}

	@Test
	void outboxRetriesThreeTimesThenGivesUp() {
		outbox.queuePlatform(new OutgoingMail(null, "TEST", null, "x@example.ch", null, "Betreff", "Text"));
		mails.failNext(3);

		assertThat(outbox.sendPending()).isZero();
		clock.advance(Duration.ofMinutes(5));
		assertThat(outbox.sendPending()).isZero();
		clock.advance(Duration.ofMinutes(10));
		assertThat(outbox.sendPending()).isZero();
		clock.advance(Duration.ofHours(1));
		assertThat(outbox.sendPending()).isZero();

		assertThat(superuser().sql("SELECT status || ':' || attempts FROM mail_outbox").query(String.class).single())
			.isEqualTo("FAILED:3");
	}

	@Test
	void outboxSendsAfterATransientFailure() {
		outbox.queuePlatform(new OutgoingMail(null, "TEST", null, "x@example.ch", null, "Betreff", "Text"));
		mails.failNext(1);
		assertThat(outbox.sendPending()).isZero();
		// Not retried before the pause.
		assertThat(outbox.sendPending()).isZero();
		clock.advance(Duration.ofMinutes(5));
		assertThat(outbox.sendPending()).isOne();
		assertThat(mails.sent()).hasSize(1);
	}

	@Test
	void oneRunSendsAtMostOneBatch() {
		for (int i = 0; i < 35; i++) {
			outbox.queuePlatform(new OutgoingMail(null, "TEST", null, "x" + i + "@example.ch", null, "Betreff", "Text"));
		}
		assertThat(outbox.sendPending()).isEqualTo(30);
		assertThat(outbox.sendPending()).isEqualTo(5);
	}

	private ResultActions setPassword(String token, String password) throws Exception {
		return mvc.perform(post("/api/auth/tokens/" + token).contentType(MediaType.APPLICATION_JSON)
			.content(json("password", password)));
	}

	private static String token(String body) {
		var m = LINK.matcher(body);
		assertThat(m.find()).as("link in mail body: %s", body).isTrue();
		return m.group(1);
	}

}
