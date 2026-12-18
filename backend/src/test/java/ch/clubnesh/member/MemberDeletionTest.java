package ch.clubnesh.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.support.BillingTest;

/** Task 4.8: delete a member, or anonymize him when he has invoices; both are logged. */
class MemberDeletionTest extends BillingTest {

	@Test
	void memberWithInvoicesIsAnonymized() throws Exception {
		String m = member("Ana", "Bezahlt", 1990, "Weg 1", "ana@example.ch");
		join(prvi, m, null);
		String run = JsonPath.read(createRun("Clanarina 2027", prvi), "$.run.id");
		send(treasurer, post("/api/invoice-runs/" + run + "/issue"), "");
		String invoice = JsonPath.<List<String>>read(runInvoices(run), "$.invoices[*].id").getFirst();

		mvc.perform(as(delete("/api/members/" + m), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.anonymized").value(true));

		Map<String, Object> row = superuser().sql("SELECT * FROM member WHERE id = ?::uuid").param(m).query().singleRow();
		assertThat(row.get("first_name")).isNull();
		assertThat(row.get("last_name")).isNull();
		assertThat(row.get("street")).isNull();
		assertThat(row.get("email")).isNull();
		assertThat(row.get("birth_date")).isNull();
		assertThat(row.get("anonymized_at")).isNotNull();
		// The invoice keeps amount and status.
		mvc.perform(as(get("/api/invoices/" + invoice), treasurer, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.total").value(360.0))
			.andExpect(jsonPath("$.status").value("ISSUED"))
			.andExpect(jsonPath("$.number").value(1100));
		// Not in the standard list, not in groups any more.
		mvc.perform(as(get("/api/members"), admin, club)).andExpect(jsonPath("$[*].id").value(
				org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem(m))));
		mvc.perform(as(get("/api/audit").param("action", "MEMBER_DELETED"), admin, club))
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].details").value(org.hamcrest.Matchers.containsString("true")));
	}

	@Test
	void memberWithoutInvoicesIsDeleted() throws Exception {
		String mother = member("Mara", "Weg", 1985, "Gasse 3", "mara@example.ch");
		String kid = id(send(admin, post("/api/members"), """
				{"firstName":"Kim","lastName":"Weg","birthDate":"2016-01-01","street":"Gasse 3","postalCode":"4500",
				 "city":"Solothurn","guardians":[{"relation":"Mutter","linkedMemberId":"%s"}]}""".formatted(mother)));

		mvc.perform(as(delete("/api/members/" + mother), admin, club)).andExpect(status().isOk())
			.andExpect(jsonPath("$.deleted").value(true));

		assertThat(superuser().sql("SELECT count(*) FROM member WHERE id = ?::uuid").param(mother).query(Long.class)
			.single()).isZero();
		// The child keeps the contact of the guardian.
		mvc.perform(as(get("/api/members/" + kid), admin, club))
			.andExpect(jsonPath("$.guardians[0].name").value("Mara Weg"))
			.andExpect(jsonPath("$.guardians[0].email").value("mara@example.ch"));
		mvc.perform(as(get("/api/members/" + mother), admin, club)).andExpect(status().isNotFound());
	}

	@Test
	void onlyTheAdminDeletes() throws Exception {
		String m = member("Ana", "Eins", 1990, "Weg 1", null);
		mvc.perform(as(delete("/api/members/" + m), treasurer, club)).andExpect(status().isForbidden());
	}

}
