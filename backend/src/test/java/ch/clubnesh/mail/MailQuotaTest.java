package ch.clubnesh.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import ch.clubnesh.mail.MailQuota.Limits;
import ch.clubnesh.support.IntegrationTest;

/** Change mail-quota-aware-queue, groups 2–4: quota, priority, rate, failure classes, maximum age and forecast. */
class MailQuotaTest extends IntegrationTest {

	@Autowired
	MailOutbox mailOutbox;

	private static final LocalDate TODAY = LocalDate.of(2027, 1, 10);

	private void limits(int daily, int monthly, int rate, int reserve) {
		mailQuota.configure(new Limits(daily, monthly, rate, reserve, ZoneOffset.UTC, Duration.ofDays(7)));
	}

	private List<UUID> queue(String kind, int count) {
		var ids = new ArrayList<UUID>();
		for (int i = 0; i < count; i++) {
			ids.add(mailOutbox.queuePlatform(new OutgoingMail(null, kind, UUID.randomUUID(), "m" + i + "@example.ch",
					null, kind + " " + i, "Text")));
			clock.advance(Duration.ofMillis(1));
		}
		return ids;
	}

	private record Row(String status, int attempts, String lastError) {
	}

	private Row row(UUID id) {
		return superuser().sql("SELECT status, attempts, last_error FROM mail_outbox WHERE id = ?")
			.param(id)
			.query(Row.class)
			.single();
	}

	private int count(String status) {
		return superuser().sql("SELECT count(*) FROM mail_outbox WHERE status = ?").param(status).query(Integer.class)
			.single();
	}

	private void nextDay() {
		clock.advance(Duration.ofDays(1));
	}

	// ---------------------------------------------------------------- 2.1

	@Test
	void priorityByKind() {
		UUID invitation = queue("INVITATION", 1).getFirst();
		UUID reset = queue("PASSWORD_RESET", 1).getFirst();
		UUID export = queue("DATA_EXPORT", 1).getFirst();
		UUID invoice = queue("INVOICE", 1).getFirst();
		UUID reminder = queue("REMINDER", 1).getFirst();

		assertThat(List.of(invitation, reset, export, invoice, reminder)).extracting(id -> superuser()
			.sql("SELECT priority FROM mail_outbox WHERE id = ?").param(id).query(Integer.class).single())
			.containsExactly(0, 0, 0, 1, 1);
	}

	// ---------------------------------------------------------------- 2.3, 2.7

	@Test
	void runAboveDailyQuotaContinuesNextDay() {
		limits(100, 0, 0, 10);
		List<UUID> ids = queue("INVOICE", 150);

		assertThat(deliverMails()).hasSize(90);
		assertThat(count("PENDING")).isEqualTo(60);
		assertThat(ids.subList(90, 150)).allSatisfy(id -> assertThat(row(id).attempts()).isZero());

		nextDay();
		assertThat(deliverMails()).hasSize(150);
		assertThat(count("SENT")).isEqualTo(150);
		assertThat(count("FAILED")).isZero();
	}

	@Test
	void withoutQuotaEverythingGoesOut() {
		queue("INVOICE", 150);

		assertThat(deliverMails()).hasSize(150);
	}

	// ---------------------------------------------------------------- 2.4

	@Test
	void monthlyQuota() {
		clock.set(Instant.parse("2027-01-30T10:00:00Z"));
		limits(0, 5, 0, 0);
		queue("INVOICE", 8);

		assertThat(deliverMails()).hasSize(5);
		nextDay();
		assertThat(deliverMails()).hasSize(5);
		nextDay();
		assertThat(deliverMails()).hasSize(8);
	}

	// ---------------------------------------------------------------- 2.5

	@Test
	void passwordResetUsesReserve() {
		limits(100, 0, 0, 10);
		queue("INVOICE", 100);
		assertThat(deliverMails()).hasSize(90);

		queue("PASSWORD_RESET", 1);

		assertThat(deliverMails()).hasSize(91).last().satisfies(m -> assertThat(m.subject()).startsWith("PASSWORD_RESET"));
		assertThat(count("PENDING")).isEqualTo(10);
	}

	@Test
	void priorityMailsGoFirst() {
		queue("INVOICE", 3);
		queue("INVITATION", 1);

		assertThat(deliverMails().getFirst().subject()).startsWith("INVITATION");
	}

	// ---------------------------------------------------------------- 2.6

	@Test
	void ratePerSecond() {
		limits(0, 0, 2, 0);
		var pauses = new ArrayList<Duration>();
		mailOutbox.sleeper(pauses::add);
		queue("INVOICE", 5);

		assertThat(deliverMails()).hasSize(5);
		assertThat(pauses).hasSize(4).allSatisfy(p -> assertThat(p).isGreaterThanOrEqualTo(Duration.ofMillis(500)));
	}

	// ---------------------------------------------------------------- 3.3

	@Test
	void providerDailyLimitDefersUntilNextDay() {
		limits(100, 0, 0, 0);
		List<UUID> ids = queue("INVOICE", 3);
		mails.failNext(1, 550, "You have reached your daily sending quota");

		assertThat(mailOutbox.sendPending()).isZero();
		assertThat(row(ids.getFirst())).satisfies(r -> {
			assertThat(r.status()).isEqualTo("PENDING");
			assertThat(r.attempts()).isZero();
			assertThat(r.lastError()).contains("quota");
		});
		clock.advance(Duration.ofHours(3));
		assertThat(mailOutbox.sendPending()).isZero();
		assertThat(mailQuota.forecast(1)).satisfies(f -> {
			assertThat(f.today()).isZero();
			assertThat(f.lastDay()).isEqualTo(TODAY.plusDays(1));
		});

		nextDay();
		assertThat(deliverMails()).hasSize(3);
	}

	@Test
	void providerRateLimitPausesBriefly() {
		List<UUID> ids = queue("INVOICE", 2);
		mails.failNext(1, 451, "Too many requests");

		assertThat(mailOutbox.sendPending()).isZero();
		assertThat(row(ids.getFirst()).attempts()).isZero();
		assertThat(mailOutbox.sendPending()).isZero();

		clock.advance(Duration.ofSeconds(61));
		assertThat(deliverMails()).hasSize(2);
	}

	// ---------------------------------------------------------------- 3.4

	@Test
	void transientFailureRetriesWithoutAttempt() {
		UUID id = queue("INVOICE", 1).getFirst();
		mails.failConnectionNext(1);

		assertThat(mailOutbox.sendPending()).isZero();
		assertThat(row(id)).satisfies(r -> {
			assertThat(r.status()).isEqualTo("PENDING");
			assertThat(r.attempts()).isZero();
		});
		assertThat(mailOutbox.sendPending()).isZero();

		clock.advance(Duration.ofMinutes(5));
		assertThat(deliverMails()).hasSize(1);
	}

	// ---------------------------------------------------------------- 3.5

	@Test
	void permanentFailureUsesAttempts() {
		UUID id = queue("INVOICE", 1).getFirst();
		mails.failNext(3);
		for (int i = 0; i < 3; i++) {
			mailOutbox.sendPending();
			clock.advance(Duration.ofMinutes(20));
		}

		assertThat(row(id)).satisfies(r -> {
			assertThat(r.status()).isEqualTo("FAILED");
			assertThat(r.attempts()).isEqualTo(3);
		});
	}

	// ---------------------------------------------------------------- 3.6

	@Test
	void tooOldMailsFail() {
		limits(1, 0, 0, 0);
		List<UUID> ids = queue("INVOICE", 2);
		assertThat(deliverMails()).hasSize(1);

		clock.advance(Duration.ofDays(7).plusMinutes(1));
		// Day 8: the quota would allow one more, but the mail is too old.
		mailOutbox.sendPending();

		assertThat(row(ids.get(1))).satisfies(r -> {
			assertThat(r.status()).isEqualTo("FAILED");
			assertThat(r.lastError()).contains("7 Tagen", "Versandkontingent");
		});
	}

	// ---------------------------------------------------------------- 4.1

	@Test
	void forecast() {
		assertThat(mailQuota.forecast(150)).isEqualTo(new MailQuota.Forecast(false, 150, TODAY));

		limits(100, 0, 0, 10);
		assertThat(mailQuota.forecast(80)).isEqualTo(new MailQuota.Forecast(false, 80, TODAY));
		assertThat(mailQuota.forecast(150)).isEqualTo(new MailQuota.Forecast(true, 90, TODAY.plusDays(1)));
		assertThat(mailQuota.forecast(300)).isEqualTo(new MailQuota.Forecast(true, 90, TODAY.plusDays(3)));

		queue("INVOICE", 150);
		assertThat(mailQuota.forecast(10)).isEqualTo(new MailQuota.Forecast(true, 0, TODAY.plusDays(1)));
		deliverMails();
		assertThat(mailQuota.forecast(10)).isEqualTo(new MailQuota.Forecast(true, 0, TODAY.plusDays(1)));
	}

	@Test
	void forecastWithMonthlyQuota() {
		clock.set(Instant.parse("2027-01-30T10:00:00Z"));
		limits(100, 120, 0, 0);

		// 100 today, 20 tomorrow (month full), the rest on 1 February.
		assertThat(mailQuota.forecast(150)).isEqualTo(new MailQuota.Forecast(true, 100, LocalDate.of(2027, 2, 1)));
	}

	@Test
	void expectedDates() {
		limits(3, 0, 0, 1);
		var refs = new ArrayList<UUID>();
		for (int i = 0; i < 5; i++) {
			UUID ref = UUID.randomUUID();
			refs.add(ref);
			mailOutbox.queuePlatform(new OutgoingMail(null, "INVOICE", ref, "x@example.ch", null, "S", "B"));
			clock.advance(Duration.ofMillis(1));
		}

		assertThat(mailQuota.expectedDates("INVOICE", refs)).containsOnlyKeys(refs.subList(2, 5))
			.containsEntry(refs.get(2), TODAY.plusDays(1))
			.containsEntry(refs.get(4), TODAY.plusDays(2));
		assertThat(mailQuota.expectedDates("REMINDER", refs)).isEmpty();
	}

}
