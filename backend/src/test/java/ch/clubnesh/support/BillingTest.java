package ch.clubnesh.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.fixtures.FixtureFiles;

/**
 * A club ready for billing: settings and invoice texts, the club account (QR-IBAN with prefix) as default, a TWINT
 * account, next invoice number 1100, the dance groups with their fees, a leader function with fee and both family
 * packages. Today is 2026-12-18; runs use the reference date 2027-01-01.
 */
public abstract class BillingTest extends IntegrationTest {

	public static final String PREFIX = "210000";

	protected UUID club;
	protected String admin;
	protected String treasurer;
	protected String clubAccount;
	protected String twintAccount;
	protected String deciji;
	protected String pripremni;
	protected String prvi;
	protected String pasivni;
	protected String leader;

	@BeforeEach
	void billingClub() throws Exception {
		clock.set(Instant.parse("2026-12-18T09:00:00Z"));
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		createUser("kassier@example.ch", club, Role.TREASURER);
		admin = login("admin@example.ch");
		treasurer = login("kassier@example.ch");
		send(admin, put("/api/club/settings"), json("name", "KUD Folklore", "street", "Vereinsweg 1", "postalCode",
				"4500", "city", "Solothurn", "contactEmail", "kassier@folklore.example.ch", "invoiceIntro",
				"Wir danken für deine Mitgliedschaft und bitten um Zahlung des Jahresbeitrags.", "invoiceClosing",
				"Herzliche Grüsse")).andExpect(status().isOk());
		clubAccount = id(send(admin, post("/api/club/accounts"), json("label", "Vereinskonto", "iban",
				FixtureFiles.CLUB_QR_IBAN, "holderName", "Kassier Muster", "holderStreet", "Kassenweg 2",
				"holderPostalCode", "4500", "holderCity", "Solothurn", "referencePrefix", PREFIX, "isDefault", true))
			.andExpect(status().isCreated()));
		twintAccount = id(send(admin, post("/api/club/accounts"), json("label", "TWINT", "iban",
				FixtureFiles.TWINT_IBAN, "holderName", "KUD Folklore", "holderPostalCode", "4500", "holderCity",
				"Solothurn")).andExpect(status().isCreated()));
		send(admin, put("/api/club/invoice-number"), "{\"nextNumber\":1100}").andExpect(status().isOk());

		deciji = group("Deciji Ansambl", 200);
		pripremni = group("Pripremni Ansambl", 280);
		prvi = group("1. Ansambl", 360);
		pasivni = group("Pasivni Clanovi", 100);
		leader = id(send(admin, post("/api/functions"), "{\"name\":\"Umetnicki Rukovodilac\",\"leader\":true}"));
		send(treasurer, put("/api/fees/functions/" + leader), "{\"fee\":100}").andExpect(status().isOk());
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 1\",\"amount\":400,\"adults\":1}");
		send(treasurer, post("/api/fees/packages"), "{\"name\":\"Familienpaket 2\",\"amount\":600,\"adults\":2}");
		send(treasurer, put("/api/fees/settings"), "{\"childMaxAge\":16,\"adultMinAge\":18,\"leaderDiscount\":100}");
	}

	protected String group(String name, int fee) throws Exception {
		String id = id(send(admin, post("/api/groups"), json("name", name)).andExpect(status().isCreated()));
		send(treasurer, put("/api/fees/groups/" + id), "{\"annualFee\":" + fee + "}").andExpect(status().isOk());
		return id;
	}

	/** A member at an address; {@code email} may be null. Born on 1 June of {@code birthYear}. */
	protected String member(String first, String last, int birthYear, String street, String email) throws Exception {
		return id(send(admin, post("/api/members"), json("firstName", first, "lastName", last, "salutation", "Frau",
				"birthDate", birthYear + "-06-01", "street", street, "postalCode", "4500", "city", "Solothurn", "email",
				email, "shipping", "EMAIL")).andExpect(status().isCreated()));
	}

	protected void join(String group, String member, String function) throws Exception {
		send(admin, post("/api/groups/" + group + "/members"), "{\"memberId\":\"" + member + "\""
				+ (function == null ? "" : ",\"functionId\":\"" + function + "\"") + ",\"validFrom\":\"2026-09-01\"}")
			.andExpect(status().isCreated());
	}

	/** Creates a run for the reference date 2027-01-01 and returns the response body. */
	protected String createRun(String title, String... groups) throws Exception {
		return send(treasurer, post("/api/invoice-runs"), "{\"title\":\"" + title + "\",\"referenceDate\":\"2027-01-01\","
				+ "\"invoiceDate\":\"2026-12-18\",\"dueDate\":\"2027-01-31\",\"groupIds\":[\"" + String.join("\",\"", groups)
				+ "\"]}")
			.andExpect(status().isCreated())
			.andReturn().getResponse().getContentAsString();
	}

	protected String runInvoices(String runId) throws Exception {
		return mvc.perform(as(get("/api/invoice-runs/" + runId), treasurer, club)).andExpect(status().isOk())
			.andReturn().getResponse().getContentAsString();
	}

	protected String invoice(String id) throws Exception {
		return mvc.perform(as(get("/api/invoices/" + id), treasurer, club)).andExpect(status().isOk()).andReturn()
			.getResponse().getContentAsString();
	}

	protected ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	protected static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
