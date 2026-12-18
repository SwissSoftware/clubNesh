package ch.clubnesh.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;

import ch.clubnesh.support.BillingTest;

/** Task 3.7: the treasurer handles money and reads members; the trainer sees no billing data. */
class RoleRightsTest extends BillingTest {

	@Test
	void trainerSeesNoInvoices() throws Exception {
		createUser("trainer@example.ch", club, Role.TRAINER);
		String trainer = login("trainer@example.ch");

		for (String path : new String[] { "/api/invoices", "/api/invoice-runs", "/api/fees", "/api/households",
				"/api/invoices/export" }) {
			mvc.perform(as(get(path), trainer, club)).andExpect(status().isForbidden());
		}
		send(trainer, post("/api/fees/preview"), json("referenceDate", "2027-01-01")).andExpect(status().isForbidden());
		send(trainer, post("/api/invoices"), "{}").andExpect(status().isForbidden());
	}

	@Test
	void treasurerDeletesMember() throws Exception {
		String m = member("Ana", "Eins", 1990, "Weg 1", null);

		mvc.perform(as(delete("/api/members/" + m), treasurer, club)).andExpect(status().isForbidden());
		send(treasurer, put("/api/members/" + m), json("firstName", "Anders")).andExpect(status().isForbidden());
		send(treasurer, post("/api/members"), json("firstName", "Neu")).andExpect(status().isForbidden());
		send(treasurer, post("/api/households"), "{\"memberIds\":[]}").andExpect(status().isForbidden());
		// Reading is allowed, and so is everything about money.
		mvc.perform(as(get("/api/members/" + m), treasurer, club)).andExpect(status().isOk());
		mvc.perform(as(get("/api/households"), treasurer, club)).andExpect(status().isOk());
		mvc.perform(as(get("/api/invoices"), treasurer, club)).andExpect(status().isOk());
		send(treasurer, post("/api/fees/packages"), json("name", "Familie gross", "amount", 800, "adults", 3))
			.andExpect(status().isCreated());
		send(treasurer, put("/api/fees/groups/" + prvi), json("annualFee", 370)).andExpect(status().isOk());
	}

}
