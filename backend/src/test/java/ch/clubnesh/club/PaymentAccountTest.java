package ch.clubnesh.club;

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
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.billing.PaymentReferences;
import ch.clubnesh.support.IntegrationTest;

/** Task 2.6: several accounts, IBAN and QR-IBAN checks, exactly one default account, reference prefix. */
class PaymentAccountTest extends IntegrationTest {

	static final String QR_IBAN = "CH44 3199 9123 0008 8901 2";
	static final String TWINT_IBAN = "CH9300762011623852957";

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void invalidIbanIsRejectedAndTheOldOneStays() throws Exception {
		String id = id(create("Vereinskonto", QR_IBAN, "123456", false).andExpect(status().isCreated()));

		mvc.perform(as(put("/api/club/accounts/" + id), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(account("Vereinskonto", "CH4431999123000889013", "123456", true)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.iban").exists());

		mvc.perform(as(get("/api/club/accounts"), admin, club)).andExpect(jsonPath("$[0].iban")
			.value("CH4431999123000889012"));
		create("Ausland", "DE89370400440532013000", null, false).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.iban").exists());
	}

	@Test
	void clubAccountAndTwintAccount() throws Exception {
		create("Vereinskonto", QR_IBAN, "123456", false).andExpect(status().isCreated())
			// The first account becomes the default account for invoices.
			.andExpect(jsonPath("$.isDefault").value(true))
			.andExpect(jsonPath("$.qrIban").value(true))
			.andExpect(jsonPath("$.holderName").value("Kassier Muster"));
		String twint = id(create("TWINT", TWINT_IBAN, null, false).andExpect(status().isCreated())
			.andExpect(jsonPath("$.isDefault").value(false))
			.andExpect(jsonPath("$.qrIban").value(false)));

		// Both are available (payment import); the default account comes first.
		createUser("kassier@example.ch", club, Role.TREASURER);
		mvc.perform(as(get("/api/club/accounts"), login("kassier@example.ch"), club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].label").value("Vereinskonto"))
			.andExpect(jsonPath("$[0].isDefault").value(true))
			.andExpect(jsonPath("$[1].label").value("TWINT"));

		// The default can move, but never disappear.
		mvc.perform(as(put("/api/club/accounts/" + twint), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(account("TWINT", TWINT_IBAN, null, true))).andExpect(status().isOk());
		assertThat(superuser().sql("SELECT label FROM payment_account WHERE is_default").query(String.class).list())
			.containsExactly("TWINT");
		mvc.perform(as(put("/api/club/accounts/" + twint), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(account("TWINT", TWINT_IBAN, null, false))).andExpect(status().isBadRequest());
		mvc.perform(as(delete("/api/club/accounts/" + twint), admin, club)).andExpect(status().isConflict());
	}

	@Test
	void bankReferencePrefix() throws Exception {
		create("Vereinskonto", QR_IBAN, "12 3456", false).andExpect(status().isCreated())
			.andExpect(jsonPath("$.referencePrefix").value("123456"));
		String prefix = superuser().sql("SELECT reference_prefix FROM payment_account").query(String.class).single();

		for (long number : new long[] { 1100, 1101, 99999 }) {
			String reference = PaymentReferences.qrReference(prefix, number);
			assertThat(reference).hasSize(27).startsWith("123456");
			assertThat(PaymentReferences.isValidQrReference(reference)).isTrue();
		}

		// Prefixes only with digits and only for a QR-IBAN.
		create("Falsch", "CH5604835012345678009", "12a", false).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.referencePrefix").exists());
		create("Ohne QR", "CH5604835012345678009", "123", false).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.referencePrefix").value("Ein Referenz-Präfix ist nur bei einer QR-IBAN möglich."));
	}

	@Test
	void trainerAndOtherClubSeeNoAccounts() throws Exception {
		String id = id(create("Vereinskonto", QR_IBAN, null, false));
		createUser("trainer@example.ch", club, Role.TRAINER);
		mvc.perform(as(get("/api/club/accounts"), login("trainer@example.ch"), club)).andExpect(status().isForbidden());

		UUID other = createClub("anderer");
		createUser("fremd@example.ch", other, Role.ADMIN);
		String fremd = login("fremd@example.ch");
		mvc.perform(as(get("/api/club/accounts"), fremd, other)).andExpect(jsonPath("$.length()").value(0));
		mvc.perform(as(delete("/api/club/accounts/" + id), fremd, other)).andExpect(status().isNotFound());
	}

	private ResultActions create(String label, String iban, String prefix, boolean isDefault) throws Exception {
		return mvc.perform(as(post("/api/club/accounts"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(account(label, iban, prefix, isDefault)));
	}

	private static String account(String label, String iban, String prefix, boolean isDefault) {
		return json("label", label, "iban", iban, "holderName", "Kassier Muster", "holderStreet", "Hauptstrasse 5",
				"holderPostalCode", "4500", "holderCity", "Solothurn", "referencePrefix", prefix, "isDefault", isDefault);
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
