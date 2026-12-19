package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

/**
 * Tasks 4.1 and 4.2: mails to helpers, one per person, priority 1, reply to the club (design decision 6).
 */
class EventMailTest extends EventTestSupport {

	String event;
	String token;
	String bar;
	String abbau;

	@BeforeEach
	void publishedEvent() throws Exception {
		event = createEvent("Sommerfest");
		bar = addShift(event, "Bar", "2027-06-19T16:00:00Z", "2027-06-19T19:00:00Z", 4);
		abbau = addShift(event, "Abbau", "2027-06-19T21:00:00Z", "2027-06-19T22:00:00Z", 4);
		publish(event);
		token = publicToken(event);
	}

	@Test
	void outboxEntriesPerAction() throws Exception {
		signup(token, "Ana", "Eins", "ana@example.ch", bar, abbau).andExpect(status().isCreated());
		signup(token, "Ben", "Zwei", "ben@example.ch", bar).andExpect(status().isCreated());
		signup(token, "Cem", "Drei", "cem@example.ch", abbau).andExpect(status().isCreated());
		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_CONFIRMATION ana@example.ch",
				"EVENT_SIGNUP_CONFIRMATION ben@example.ch", "EVENT_SIGNUP_CONFIRMATION cem@example.ch");
		var kinds = superuser().sql("""
				SELECT DISTINCT priority || ' ' || reply_to || ' ' || club_id FROM mail_outbox WHERE kind LIKE 'EVENT_%'""")
			.query(String.class).list();
		assertThat(kinds).containsExactly("1 " + CONTACT + " " + club);

		// Shift deleted: the two helpers of "Bar".
		superuser().sql("DELETE FROM mail_outbox").update();
		mvc.perform(as(delete("/api/events/" + event + "/shifts/" + bar), admin, club)).andExpect(status().isNoContent());
		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_REMOVED ana@example.ch",
				"EVENT_SIGNUP_REMOVED ben@example.ch");

		// Removed by the admin: one mail.
		superuser().sql("DELETE FROM mail_outbox").update();
		String cemId = JsonPath.<net.minidev.json.JSONArray>read(detail(event),
				"$.shifts[0].signups[?(@.lastName == 'Drei')].id").get(0).toString();
		mvc.perform(as(delete("/api/events/" + event + "/signups/" + cemId), admin, club)).andExpect(status().isOk());
		assertThat(eventMails()).containsExactly("EVENT_SIGNUP_REMOVED cem@example.ch");

		// Cancelled: one mail per person, also with several shifts.
		String kasse = addShift(event, "Kasse", "2027-06-19T12:00:00Z", "2027-06-19T14:00:00Z", 4);
		signup(token, "Dora", "Vier", "dora@example.ch", kasse, abbau).andExpect(status().isCreated());
		send(admin, post("/api/events/" + event + "/shifts/" + kasse + "/signups"),
				json("firstName", "Tom", "lastName", "Telefon", "phone", "079")).andExpect(status().isCreated());
		superuser().sql("DELETE FROM mail_outbox").update();
		setStatus(event, "CANCELLED").andExpect(status().isOk());
		assertThat(eventMails()).containsExactly("EVENT_CANCELLED ana@example.ch", "EVENT_CANCELLED dora@example.ch");
		var sent = deliverMails();
		assertThat(sent).hasSize(2);
		assertThat(sent.get(0).subject()).isEqualTo("Abgesagt: Sommerfest");
		assertThat(sent.get(0).replyTo()).isEqualTo(CONTACT);
	}

	@Test
	void confirmationListsTimesInSwissTimeAndThePersonalLink() throws Exception {
		signup(token, "Lea", "Helfer", "lea@example.ch", abbau, bar).andExpect(status().isCreated());
		String personal = personalToken("lea@example.ch");

		var mail = deliverMails().getFirst();

		assertThat(mail.to()).isEqualTo("lea@example.ch");
		assertThat(mail.replyTo()).isEqualTo(CONTACT);
		assertThat(mail.subject()).isEqualTo("Eintrag bestätigt: Sommerfest");
		assertThat(mail.body()).startsWith("Hallo Lea")
			.contains("\"Sommerfest\" von Tanzverein Muster")
			.contains("Samstag, 19.06.2027, 14:00–Sonntag, 20.06.2027, 00:00\nTurnhalle Nord")
			.contains("- Bar: Samstag, 19.06.2027, 18:00–21:00\n- Abbau: Samstag, 19.06.2027, 23:00–Sonntag, 20.06.2027, 00:00")
			.contains("http://localhost:5180/e/signup/" + personal + "\n")
			.endsWith("\n\nBei Fragen antworten Sie einfach auf diese E-Mail.\n\nFreundliche Grüsse\nTanzverein Muster");
	}

	@Test
	void withoutContactAddressNoReplyHint() throws Exception {
		superuser().sql("UPDATE club SET contact_email = NULL WHERE id = ?").param(club).update();
		signup(token, "Lea", "Helfer", "lea@example.ch", bar).andExpect(status().isCreated());
		setStatus(event, "CANCELLED").andExpect(status().isOk());

		var sent = deliverMails();

		assertThat(sent).hasSize(2).allSatisfy(mail -> {
			assertThat(mail.replyTo()).isNull();
			assertThat(mail.body()).doesNotContain("antworten").doesNotContain("\n\n\n")
				.endsWith("\n\nFreundliche Grüsse\nTanzverein Muster");
		});
	}

}
