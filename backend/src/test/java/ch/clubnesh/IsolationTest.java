package ch.clubnesh;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.fixtures.CamtFixture;
import ch.clubnesh.fixtures.ClubdeskCsvFixture;
import ch.clubnesh.fixtures.ClubdeskInvoiceCsvFixture;
import ch.clubnesh.fixtures.FixtureFiles;
import ch.clubnesh.fixtures.SyntheticCredit;
import ch.clubnesh.support.BillingTest;

/**
 * Task 11.1: two complete clubs. A user with all roles in club B calls every endpoint with IDs of club A and gets 404
 * or 403; nothing of club A changes, and the lists of club B show nothing of club A.
 */
class IsolationTest extends BillingTest {

	private static final Pattern VARIABLE = Pattern.compile("\\{(\\w+)}");

	/** Endpoints outside the club context: tokens from links, platform operator. */
	private static final List<String> EXCLUDED = List.of("/api/auth/", "/api/exports/download/", "/api/platform/",
			"/api/public/");

	@Autowired
	@Qualifier("requestMappingHandlerMapping")
	RequestMappingHandlerMapping mappings;

	/** IDs of club A by variable name or by the path segment before {@code {id}}. */
	private final Map<String, String> ids = new LinkedHashMap<>();

	@Test
	void everyEndpointRejectsIdsOfTheOtherClub() throws Exception {
		buildClubA();
		UUID clubB = createClub("zweiter-verein");
		createUser("b@example.ch", clubB, Role.ADMIN, Role.TREASURER, Role.TRAINER);
		String b = login("b@example.ch");
		Map<String, Long> before = rowsOfClubA();

		var failures = new ArrayList<String>();
		int calls = 0;
		for (RequestMappingInfo info : mappings.getHandlerMethods().keySet()) {
			for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
				if (!pattern.contains("{") || EXCLUDED.stream().anyMatch(pattern::startsWith)) {
					continue;
				}
				String path = resolve(pattern);
				Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
				for (RequestMethod method : methods) {
					calls++;
					var req = request(HttpMethod.valueOf(method.name()), path);
					if (method == RequestMethod.GET) {
						req.param("from", "2026-01-01").param("to", "2027-12-31");
					}
					if (method == RequestMethod.POST || method == RequestMethod.PUT) {
						req.contentType(MediaType.APPLICATION_JSON).content(body(pattern));
					}
					int status = mvc.perform(as(req, b, clubB)).andReturn().getResponse().getStatus();
					if (status != 404 && status != 403) {
						failures.add(method + " " + pattern + " -> " + status);
					}
				}
			}
		}

		assertThat(calls).isGreaterThan(60);
		assertThat(failures).isEmpty();
		assertThat(rowsOfClubA()).isEqualTo(before);

		// The lists of club B contain nothing of club A.
		for (String list : new String[] { "/api/members", "/api/groups", "/api/invoices", "/api/invoice-runs",
				"/api/payments", "/api/payment-imports", "/api/reminders", "/api/club/accounts", "/api/custom-fields",
				"/api/closures", "/api/member-imports", "/api/users", "/api/events", "/api/invoice-imports" }) {
			String body = mvc.perform(as(get(list), b, clubB)).andExpect(status().isOk()).andReturn().getResponse()
				.getContentAsString();
			for (String id : ids.values()) {
				assertThat(body).as(list).doesNotContain(id);
			}
		}
		String openItems = mvc.perform(as(get("/api/open-items"), b, clubB)).andReturn().getResponse()
			.getContentAsString();
		assertThat((Integer) JsonPath.read(openItems, "$.count")).isZero();
		// With the club header of club A the user of club B gets nothing.
		mvc.perform(as(get("/api/members"), b, club)).andExpect(status().isForbidden());
	}

	/** Club A with data in every area the endpoints touch. */
	private void buildClubA() throws Exception {
		String m = member("Ana", "Isoliert", 1990, "Weg 1", "ana@example.ch");
		String kid = member("Kim", "Isoliert", 2016, "Weg 1", null);
		ids.put("memberId", m);
		ids.put("members", m);
		ids.put("groupId", prvi);
		ids.put("groups", prvi);
		ids.put("functionId", leader);
		ids.put("functions", leader);
		ids.put("accounts", clubAccount);
		join(prvi, m, null);
		ids.put("membershipId", sql("SELECT id FROM group_membership WHERE club_id = ? LIMIT 1"));

		String trainer = createUser("trainer-a@example.ch", club, Role.TRAINER).toString();
		send(admin, post("/api/groups/" + prvi + "/trainers"), "{\"userId\":\"" + trainer + "\"}");
		ids.put("userId", trainer);
		ids.put("users", trainer);

		ids.put("series", id(send(admin, post("/api/groups/" + prvi + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2026-12-01","validTo":"2027-03-31"}""")));
		String training = sql("SELECT id FROM training WHERE club_id = ? ORDER BY date LIMIT 1");
		ids.put("trainings", training);
		send(admin, put("/api/trainings/" + training + "/attendance/" + m),
				json("status", "PRESENT", "recordedAt", "2026-12-18T08:00:00Z")).andExpect(status().isOk());
		send(admin, post("/api/trainings/" + training + "/guests"), json("name", "Gast Isoliert"))
			.andExpect(status().isCreated());
		ids.put("guestId", sql("SELECT id FROM training_guest WHERE club_id = ? LIMIT 1"));
		ids.put("closures", id(send(admin, post("/api/closures"),
				"{\"label\":\"Ferien\",\"fromDate\":\"2027-07-01\",\"toDate\":\"2027-07-31\"}")));
		ids.put("custom-fields", id(send(admin, post("/api/custom-fields"), "{\"name\":\"Grösse\",\"type\":\"NUMBER\"}")));
		ids.put("packages", sql("SELECT id FROM family_package WHERE club_id = ? LIMIT 1"));

		// Households: import with suggestions, one household, one notice.
		String imp = id(mvc.perform(as(multipart("/api/member-imports").file(new MockMultipartFile("file",
				"mitglieder.csv", "text/csv", ClubdeskCsvFixture.csv().getBytes(StandardCharsets.UTF_8))), admin, club)));
		mvc.perform(as(post("/api/member-imports/" + imp + "/confirm"), admin, club)).andExpect(status().isOk());
		ids.put("member-imports", imp);
		send(admin, post("/api/households"), "{\"memberIds\":[\"" + m + "\",\"" + kid + "\"]}");
		ids.put("households", sql("SELECT household_id FROM household_member WHERE club_id = ? AND member_id = '" + m
				+ "'"));
		ids.put("suggestions", sql("SELECT id FROM household_suggestion WHERE club_id = ? LIMIT 1"));
		superuser().sql("INSERT INTO household_notice (club_id, member_id, kind) VALUES (?, ?::uuid, 'MOVED_OUT')")
			.params(club, kid).update();
		ids.put("notices", sql("SELECT id FROM household_notice WHERE club_id = ? LIMIT 1"));

		// Invoices, payment, reminder, export.
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		ids.put("invoice-runs", run);
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String invoice = sql("SELECT id FROM invoice WHERE club_id = ? AND recipient_member_id = '" + m + "'");
		ids.put("invoices", invoice);
		ids.put("invoiceId", invoice);
		String reference = sql("SELECT reference FROM invoice WHERE club_id = ? AND recipient_member_id = '" + m + "'");
		String result = mvc.perform(as(multipart("/api/payments/import").file(new MockMultipartFile("file", "camt.xml",
				null, CamtFixture.camt054(FixtureFiles.CLUB_QR_IBAN,
						List.of(SyntheticCredit.qr(java.time.LocalDate.of(2026, 12, 17), "100.00", reference, "Ana", "T-1")))
					.getBytes(StandardCharsets.UTF_8))).param("format", "CAMT"), treasurer, club))
			.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		ids.put("payment-imports", JsonPath.read(result, "$.importId"));
		ids.put("payments", sql("SELECT id FROM payment WHERE club_id = ? LIMIT 1"));
		superuser().sql("UPDATE invoice SET due_date = '2026-12-01', invoice_date = '2026-11-01' WHERE id = ?::uuid")
			.param(invoice).update();
		String reminders = send(treasurer, post("/api/reminders"), "{\"level\":1,\"invoiceIds\":[\"" + invoice + "\"]}")
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		assertThat((Integer) JsonPath.read(reminders, "$.emailed")).isEqualTo(1);
		ids.put("batchId", JsonPath.read(reminders, "$.batchId"));
		ids.put("exports", JsonPath.read(mvc.perform(as(post("/api/exports"), admin, club)).andReturn().getResponse()
			.getContentAsString(), "$.id"));

		// Clubdesk invoice import (change import-clubdesk-invoices): one confirmed, one still in preview.
		String invoiceImport = id(mvc.perform(as(multipart("/api/invoice-imports").file(new MockMultipartFile("file",
				"rechnungen.csv", "text/csv", ClubdeskInvoiceCsvFixture.csv().getBytes(StandardCharsets.UTF_8))),
				treasurer, club)));
		mvc.perform(as(post("/api/invoice-imports/" + invoiceImport + "/confirm"), treasurer, club))
			.andExpect(status().isOk());
		ids.put("invoice-imports", id(mvc.perform(as(multipart("/api/invoice-imports").file(new MockMultipartFile(
				"file", "rechnungen.csv", "text/csv", ClubdeskInvoiceCsvFixture.csv().getBytes(StandardCharsets.UTF_8))),
				treasurer, club))));
		ids.put("invoiceImport", invoiceImport);

		// Event with shift and signup (change add-event-staffing).
		String event = id(send(admin, post("/api/events"), json("title", "Fest Isoliert", "startsAt",
				"2027-06-19T12:00:00Z", "endsAt", "2027-06-19T22:00:00Z")));
		ids.put("events", event);
		String shift = id(send(admin, post("/api/events/" + event + "/shifts"), json("task", "Bar", "startsAt",
				"2027-06-19T16:00:00Z", "endsAt", "2027-06-19T19:00:00Z", "needed", 3)));
		ids.put("shiftId", shift);
		send(admin, post("/api/events/" + event + "/shifts/" + shift + "/signups"),
				json("firstName", "Eva", "lastName", "Isoliert", "email", "eva@example.ch"))
			.andExpect(status().isCreated());
		ids.put("signupId", sql("SELECT id FROM event_signup WHERE club_id = ? LIMIT 1"));
		assertThat(ids.values()).doesNotContainNull();
	}

	private String resolve(String pattern) {
		Matcher m = VARIABLE.matcher(pattern);
		var sb = new StringBuilder();
		while (m.find()) {
			String name = m.group(1);
			String id = ids.get(name);
			if (id == null) {
				String before = pattern.substring(0, m.start() - 1);
				id = ids.get(before.substring(before.lastIndexOf('/') + 1));
			}
			if (id == null) {
				throw new IllegalStateException("No ID of club A for " + name + " in " + pattern);
			}
			m.appendReplacement(sb, id);
		}
		m.appendTail(sb);
		return sb.toString();
	}

	/** A body that passes validation where possible, so the lookup of the foreign ID decides. */
	private String body(String pattern) {
		String member = ids.get("members");
		String invoice = ids.get("invoices");
		String user = ids.get("users");
		if (pattern.endsWith("/allocations")) {
			return "{\"allocations\":[{\"invoiceId\":\"" + invoice + "\"}]}";
		}
		if (pattern.endsWith("/members") || pattern.endsWith("/recipient")) {
			return "{\"memberId\":\"" + member + "\"}";
		}
		if (pattern.endsWith("/trainers")) {
			return "{\"userId\":\"" + user + "\",\"userIds\":[\"" + user + "\"]}";
		}
		return """
				{"reason":"Test","name":"Test","status":"PRESENT","recordedAt":"2026-12-18T08:00:00Z","email":"x@example.ch",
				 "annualFee":1,"fee":1,"amount":1,"adults":1,"label":"Test","title":"Test","roles":["ADMIN"],
				 "date":"2026-12-22","startTime":"18:00","endTime":"19:00","weekday":2,"validFrom":"2027-01-01",
				 "firstName":"Test","lastName":"Test","iban":"CH9300762011623852957","holderName":"Test",
				 "holderPostalCode":"4500","holderCity":"Solothurn","entries":[]}""";
	}

	private String sql(String query) {
		return superuser().sql(query).param(1, club).query((rs, n) -> rs.getString(1)).single();
	}

	/** Number of rows of club A in every table with club_id, to see that nothing changed. */
	private Map<String, Long> rowsOfClubA() {
		var result = new TreeMap<String, Long>();
		for (String table : superuser().sql("""
				SELECT table_name FROM information_schema.columns
				WHERE table_schema = 'public' AND column_name = 'club_id'
				  AND table_name IN (SELECT table_name FROM information_schema.tables WHERE table_type = 'BASE TABLE')
				  AND table_name NOT IN ('audit_event', 'mail_outbox', 'session', 'login_attempt')""")
			.query(String.class).list()) {
			result.put(table, superuser().sql("SELECT count(*) FROM " + table + " WHERE club_id = ?").param(club)
				.query(Long.class).single());
		}
		return result;
	}

}
