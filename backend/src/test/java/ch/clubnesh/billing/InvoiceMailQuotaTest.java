package ch.clubnesh.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.mail.MailQuota.Limits;
import ch.clubnesh.support.BillingTest;

/** Change mail-quota-aware-queue: invoices and reminders waiting for the mail quota (tasks 3.6, 4.2, 4.3). */
class InvoiceMailQuotaTest extends BillingTest {

	private static final String TODAY = "2026-12-18";
	private static final String TOMORROW = "2026-12-19";

	private void limits(int daily, int reserve) {
		mailQuota.configure(new Limits(daily, 0, 0, reserve, ZoneOffset.UTC, Duration.ofDays(7)));
	}

	private String issueRunWith(int emails) throws Exception {
		for (int i = 0; i < emails; i++) {
			join(prvi, member("Ana" + i, "Muster" + i, 1990, "Weg " + (i + 1), "ana" + i + "@example.ch"), null);
		}
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "").andExpect(status().isAccepted());
		return run;
	}

	// ---------------------------------------------------------------- 4.2

	@Test
	void forecastEndpoint() throws Exception {
		limits(3, 1);
		send(treasurer, get("/api/mail/forecast?count=5"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.limited").value(true))
			.andExpect(jsonPath("$.today").value(2))
			.andExpect(jsonPath("$.lastDay").value("2026-12-20"));
		send(admin, get("/api/mail/forecast?count=1"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.limited").value(false))
			.andExpect(jsonPath("$.lastDay").value(TODAY));

		createUser("trainer@example.ch", club, Role.TRAINER);
		send(login("trainer@example.ch"), get("/api/mail/forecast?count=1"), "").andExpect(status().isForbidden());
	}

	// ---------------------------------------------------------------- 4.3

	@Test
	void waitingInvoicesShowExpectedSendDate() throws Exception {
		limits(3, 1);
		String run = issueRunWith(4);

		assertThat(deliverMails()).hasSize(2);
		List<Map<String, Object>> rows = JsonPath.read(runInvoices(run), "$.invoices");
		assertThat(rows).extracting(r -> r.get("deliveryStatus")).containsOnly("EMAIL_SENT", "EMAIL_QUEUED");
		assertThat(rows).filteredOn(r -> "EMAIL_QUEUED".equals(r.get("deliveryStatus"))).hasSize(2)
			.allSatisfy(r -> assertThat(r.get("expectedSendDate")).isEqualTo(TOMORROW));
		assertThat(rows).filteredOn(r -> "EMAIL_SENT".equals(r.get("deliveryStatus")))
			.allSatisfy(r -> assertThat(r.get("expectedSendDate")).isNull());
		String waiting = rows.stream().filter(r -> "EMAIL_QUEUED".equals(r.get("deliveryStatus"))).findFirst()
			.map(r -> (String) r.get("id")).orElseThrow();
		assertThat((String) JsonPath.read(invoice(waiting), "$.expectedSendDate")).isEqualTo(TOMORROW);

		clock.advance(Duration.ofDays(1));
		assertThat(deliverMails()).hasSize(4);
		assertThat(JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].deliveryStatus"))
			.containsOnly("EMAIL_SENT");
	}

	@Test
	void waitingRemindersShowExpectedSendDate() throws Exception {
		String run = issueRunWith(3);
		deliverMails();
		List<String> ids = JsonPath.read(runInvoices(run), "$.invoices[*].id");
		clock.advance(Duration.ofDays(90));
		treasurer = login("kassier@example.ch");
		limits(1, 0);

		String result = send(treasurer, post("/api/reminders"),
				"{\"level\":1,\"invoiceIds\":" + JsonPath.parse(ids).jsonString() + "}")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		String batch = JsonPath.read(result, "$.batchId");
		deliverMails();

		String list = mvc.perform(as(get("/api/reminders?batchId=" + batch), treasurer, club)).andReturn().getResponse()
			.getContentAsString();
		assertThat(JsonPath.<List<String>>read(list, "$[?(@.deliveryStatus == 'EMAIL_QUEUED')].expectedSendDate"))
			.hasSize(2).doesNotContainNull();
	}

	// ---------------------------------------------------------------- 3.6

	@Test
	void invoiceFailsWhenQuotaNeverSuffices() throws Exception {
		limits(1, 0);
		String run = issueRunWith(2);
		deliverMails();

		clock.advance(Duration.ofDays(7).plusMinutes(1));
		outbox.sendPending();

		List<Map<String, Object>> rows = JsonPath.read(runInvoices(run), "$.invoices");
		String failed = rows.stream().filter(r -> "EMAIL_FAILED".equals(r.get("deliveryStatus"))).findFirst()
			.map(r -> (String) r.get("id")).orElseThrow();
		assertThat((String) JsonPath.read(invoice(failed), "$.deliveryError")).contains("Versandkontingent");
		send(treasurer, post("/api/invoices/" + failed + "/to-print"), "").andExpect(status().isOk())
			.andExpect(jsonPath("$.deliveryStatus").value("PRINT"));
	}

}
