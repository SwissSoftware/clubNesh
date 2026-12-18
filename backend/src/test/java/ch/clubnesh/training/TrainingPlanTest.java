package ch.clubnesh.training;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.auth.Role;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.support.IntegrationTest;

/** Tasks 5.5 and 5.6: series, closures and single trainings. */
class TrainingPlanTest extends IntegrationTest {

	@Autowired
	TrainingService trainings;

	@Autowired
	org.springframework.transaction.PlatformTransactionManager txManager;

	UUID club;
	String admin;
	String trainer;
	String group;

	@BeforeEach
	void group() throws Exception {
		// Early summer, so the whole season lies within the 12-month horizon.
		clock.set(Instant.parse("2027-07-01T08:00:00Z"));
		club = createClub("folklore");
		createUser("admin@example.ch", club, Role.ADMIN);
		admin = login("admin@example.ch");
		group = id(send(admin, post("/api/groups"), "{\"name\":\"U12\"}"));
		UUID user = createUser("trainer@example.ch", club, Role.TRAINER);
		send(admin, post("/api/groups/" + group + "/trainers"), "{\"userId\":\"" + user + "\"}");
		trainer = login("trainer@example.ch");
	}

	@Test
	void seriesWithHolidays() throws Exception {
		send(admin, post("/api/closures"), "{\"label\":\"Herbstferien\",\"fromDate\":\"2027-10-06\",\"toDate\":\"2027-10-19\"}")
			.andExpect(status().isCreated());
		send(trainer, post("/api/groups/" + group + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2027-08-01","validTo":"2028-06-30"}""")
			.andExpect(status().isCreated());

		List<String> dates = dates("2027-01-01", "2028-12-31");
		List<String> expected = LocalDate.of(2027, 8, 1).datesUntil(LocalDate.of(2028, 7, 1))
			.filter(d -> d.getDayOfWeek() == DayOfWeek.TUESDAY)
			.filter(d -> d.isBefore(LocalDate.of(2027, 10, 6)) || d.isAfter(LocalDate.of(2027, 10, 19)))
			.map(LocalDate::toString)
			.toList();
		assertThat(dates).isEqualTo(expected).doesNotContain("2027-10-12", "2027-10-19").contains("2027-10-05");
	}

	@Test
	void horizonIsExtendedNightly() throws Exception {
		send(trainer, post("/api/groups/" + group + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2027-08-01","validTo":"2029-06-30"}""");
		assertThat(dates("2028-07-01", "2029-12-31")).isEmpty();

		clock.set(Instant.parse("2028-01-02T01:30:00Z"));
		admin = login("admin@example.ch");
		int extended = TenantContext.callAs(club,
				() -> new org.springframework.transaction.support.TransactionTemplate(txManager).execute(s -> trainings.extendAll()));
		assertThat(extended).isEqualTo(1);
		assertThat(dates("2028-07-01", "2029-12-31")).isNotEmpty().allMatch(d -> d.compareTo("2029-01-02") <= 0);
	}

	@Test
	void changeSeriesWithoutLoss() throws Exception {
		String series = id(send(trainer, post("/api/groups/" + group + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2027-06-01","validTo":"2027-12-31"}"""));
		// One future training already has attendance; one past training has none.
		UUID withAttendance = trainingOn("2027-09-07");
		UUID member = superuser().sql("INSERT INTO member (club_id, number, last_name) VALUES (?, 1, 'Muster') RETURNING id")
			.param(club).query(UUID.class).single();
		superuser().sql("""
				INSERT INTO attendance (club_id, training_id, member_id, status, recorded_at) VALUES (?, ?, ?, 'EXCUSED', now())""")
			.params(club, withAttendance, member).update();

		send(trainer, put("/api/series/" + series + "?from=2027-09-01"), """
				{"weekday":2,"startTime":"17:30","endTime":"19:00","validFrom":"2027-09-01","validTo":"2027-12-31"}""")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.validFrom").value("2027-09-01"));

		// Past trainings unchanged.
		assertThat(time("2027-06-29")).isEqualTo("18:00:00");
		// The training with attendance keeps its time, all other future ones moved.
		assertThat(time("2027-09-07")).isEqualTo("18:00:00");
		assertThat(time("2027-09-14")).isEqualTo("17:30:00");
		assertThat(time("2027-08-31")).isEqualTo("18:00:00");
		assertThat(dates("2027-09-07", "2027-09-07")).hasSize(1);
		assertThat(dates("2027-06-01", "2027-12-31")).doesNotHaveDuplicates();
	}

	@Test
	void cancelTraining() throws Exception {
		String id = id(send(trainer, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-07-06\",\"startTime\":\"18:00\",\"endTime\":\"19:30\"}"));
		send(trainer, post("/api/trainings/" + id + "/cancel"), "{\"reason\":\"\"}").andExpect(status().isBadRequest());
		send(trainer, post("/api/trainings/" + id + "/cancel"), "{\"reason\":\"Halle belegt\"}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.cancelled").value(true))
			.andExpect(jsonPath("$.cancelReason").value("Halle belegt"));
	}

	@Test
	void moveSingleTrainingAndAddExtra() throws Exception {
		send(trainer, post("/api/groups/" + group + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2027-07-01","validTo":"2027-07-31"}""");
		UUID tuesday = trainingOn("2027-07-13");
		send(trainer, put("/api/trainings/" + tuesday), """
				{"date":"2027-07-14","startTime":"19:00","endTime":"20:30","location":"Turnhalle Süd"}""")
			.andExpect(jsonPath("$.date").value("2027-07-14"))
			.andExpect(jsonPath("$.location").value("Turnhalle Süd"));
		send(trainer, post("/api/groups/" + group + "/trainings"),
				"{\"date\":\"2027-07-17\",\"startTime\":\"10:00\",\"endTime\":\"12:00\"}").andExpect(status().isCreated());

		// The moved training is not created again by the series.
		TenantContext.runAs(club, () -> new org.springframework.transaction.support.TransactionTemplate(txManager)
			.executeWithoutResult(s -> trainings.extendAll()));
		assertThat(dates("2027-07-01", "2027-07-31"))
			.containsExactly("2027-07-06", "2027-07-14", "2027-07-17", "2027-07-20", "2027-07-27");
		mvc.perform(as(get("/api/trainings/upcoming").param("days", "7"), trainer, club))
			.andExpect(jsonPath("$[0].date").value("2027-07-06"));
	}

	@Test
	void holidaysEnteredLater() throws Exception {
		send(trainer, post("/api/groups/" + group + "/series"), """
				{"weekday":2,"startTime":"18:00","endTime":"19:30","validFrom":"2028-01-01","validTo":"2028-03-31"}""");
		UUID withAttendance = trainingOn("2028-02-08");
		UUID member = superuser().sql("INSERT INTO member (club_id, number, last_name) VALUES (?, 1, 'Muster') RETURNING id")
			.param(club).query(UUID.class).single();
		superuser().sql("""
				INSERT INTO attendance (club_id, training_id, member_id, status, recorded_at) VALUES (?, ?, ?, 'EXCUSED', now())""")
			.params(club, withAttendance, member).update();

		String closure = id(send(admin, post("/api/closures"),
				"{\"label\":\"Sportferien\",\"fromDate\":\"2028-02-05\",\"toDate\":\"2028-02-20\"}"));

		assertThat(superuser().sql("SELECT date::text || ' ' || cancelled || ' ' || coalesce(cancel_reason, '') FROM training "
				+ "WHERE date BETWEEN '2028-02-01' AND '2028-02-22' ORDER BY date").query(String.class).list())
			.containsExactly("2028-02-01 false ", "2028-02-08 false ", "2028-02-15 true Sportferien", "2028-02-22 false ");

		// Removing the holidays lets the trainings take place again.
		mvc.perform(as(delete("/api/closures/" + closure), admin, club)).andExpect(status().isNoContent());
		assertThat(superuser().sql("SELECT count(*) FROM training WHERE cancelled").query(Long.class).single()).isZero();
	}

	// ---------------------------------------------------------------- helpers

	private List<String> dates(String from, String to) throws Exception {
		String body = mvc.perform(as(get("/api/groups/" + group + "/trainings").param("from", from).param("to", to),
				admin, club)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		return JsonPath.read(body, "$[*].date");
	}

	private UUID trainingOn(String date) {
		return superuser().sql("SELECT id FROM training WHERE date = ?::date").param(date).query(UUID.class).single();
	}

	private String time(String date) {
		return superuser().sql("SELECT start_time::text FROM training WHERE date = ?::date").param(date)
			.query(String.class).single();
	}

	private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
		return mvc.perform(as(request, token, club).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String id(ResultActions result) throws Exception {
		return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
	}

}
