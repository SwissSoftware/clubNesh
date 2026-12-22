package ch.clubnesh.club;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.auth.Role;
import ch.clubnesh.common.Counters;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.support.IntegrationTest;

/** Task 2.7: the next invoice number can be set, but never at or below a number already issued. */
class InvoiceNumberTest extends IntegrationTest {

	@Autowired
	Counters counters;

	@Autowired
	TransactionTemplate tx;

	UUID club;
	String admin;

	@BeforeEach
	void club() throws Exception {
		club = createClub("fcmuster");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
	}

	@Test
	void continueClubdeskNumbers() throws Exception {
		setNext(1100).andExpect(status().isOk()).andExpect(jsonPath("$.nextNumber").value(1100));

		// Issuing takes the numbers in order (task 8.5 does this on release).
		assertThat(issue()).isEqualTo(1100);
		assertThat(issue()).isEqualTo(1101);
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1102))
			.andExpect(jsonPath("$.highestIssued").value(1101));
	}

	@Test
	void resetBelowIssuedNumbersIsRejected() throws Exception {
		setNext(1100);
		long last = 0;
		for (int i = 0; i <= 20; i++) {
			last = issue();
		}
		assertThat(last).isEqualTo(1120);

		setNext(1050).andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.detail").value("Die nächste Nummer muss grösser sein als die höchste vergebene Nummer (1120)."));
		setNext(1120).andExpect(status().isBadRequest());
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1121));

		// Jumping ahead is allowed.
		setNext(2000).andExpect(status().isOk());
		assertThat(issue()).isEqualTo(2000);
	}

	@Test
	void eachClubHasItsOwnNumbers() throws Exception {
		setNext(1100);
		UUID other = createClub("anderer");
		long otherFirst = TenantContext.callAs(other, () -> tx.execute(s -> counters.take(Counters.INVOICE)));
		assertThat(otherFirst).isEqualTo(1);
		assertThat(issue()).isEqualTo(1100);
	}

	/** Spec invoice-import, "Nummern fortführen". */
	@Test
	void raiseToContinuesAfterImportedNumbers() throws Exception {
		setNext(1100);
		raiseTo(1281);
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1282))
			.andExpect(jsonPath("$.highestIssued").value(1281));
		assertThat(issue()).isEqualTo(1282);
	}

	/** Spec invoice-import, "Nächste Nummer schon höher". */
	@Test
	void raiseToKeepsAHigherNextNumber() throws Exception {
		setNext(1300);
		raiseTo(1281);
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1300));
		raiseTo(1000);
		mvc.perform(as(get("/api/club/invoice-number"), admin, club)).andExpect(jsonPath("$.nextNumber").value(1300))
			.andExpect(jsonPath("$.highestIssued").value(1281));
	}

	@Test
	void setNextRejectsImportedNumbersAfterRaise() throws Exception {
		setNext(1100);
		raiseTo(1281);
		setNext(1281).andExpect(status().isBadRequest());
		setNext(1200).andExpect(status().isBadRequest());
		setNext(1282).andExpect(status().isOk());
	}

	private void raiseTo(long highest) {
		TenantContext.runAs(club, () -> tx.executeWithoutResult(s -> counters.raiseTo(Counters.INVOICE, highest)));
	}

	private long issue() {
		return TenantContext.callAs(club, () -> tx.execute(s -> counters.take(Counters.INVOICE)));
	}

	private org.springframework.test.web.servlet.ResultActions setNext(long next) throws Exception {
		return mvc.perform(as(put("/api/club/invoice-number"), admin, club).contentType(MediaType.APPLICATION_JSON)
			.content(json("nextNumber", next)));
	}

}
