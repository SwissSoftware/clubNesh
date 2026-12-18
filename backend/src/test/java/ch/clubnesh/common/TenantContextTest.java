package ch.clubnesh.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.club.ClubRepository;
import ch.clubnesh.support.IntegrationTest;

/** Task 2.2: app.club_id per transaction, no rows without a club, nothing left on the pooled connection. */
@SpringBootTest(properties = "spring.datasource.hikari.maximum-pool-size=1")
class TenantContextTest extends IntegrationTest {

	@Autowired
	TransactionTemplate tx;

	@Autowired
	ClubRepository clubs;

	UUID clubA;
	UUID clubB;

	@BeforeEach
	void twoClubs() {
		clubA = newClub("tenant-a");
		clubB = newClub("tenant-b");
		superuser().sql("INSERT INTO club_counter (club_id, name, next_value) VALUES (?, 'invoice', 1100), (?, 'invoice', 5)")
			.params(clubA, clubB)
			.update();
	}

	@Test
	void transactionSeesOnlyTheCurrentClub() {
		long next = TenantContext.callAs(clubA, () -> tx.execute(s -> jdbc
			.sql("SELECT next_value FROM club_counter").query(Long.class).single()));
		assertThat(next).isEqualTo(1100);

		String name = TenantContext.callAs(clubB, () -> tx.execute(s -> clubs.findCurrent().orElseThrow().code()));
		assertThat(name).startsWith("tenant-b");
	}

	@Test
	void withoutClubThereAreNoRows() {
		Long rows = tx.execute(s -> jdbc.sql("SELECT count(*) FROM club_counter").query(Long.class).single());
		assertThat(rows).isZero();
		Optional<ClubRepository.ClubRow> club = tx.execute(s -> clubs.findCurrent());
		assertThat(club).isEmpty();
	}

	@Test
	void clubDoesNotLeakThroughThePool() {
		// One connection in the pool: both transactions run on the same database session.
		int pidWithClub = TenantContext.callAs(clubA, () -> tx.execute(s -> {
			assertThat(jdbc.sql("SELECT count(*) FROM club_counter").query(Long.class).single()).isOne();
			return jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single();
		}));

		int pidWithout = tx.execute(s -> {
			assertThat(jdbc.sql("SELECT count(*) FROM club_counter").query(Long.class).single()).isZero();
			return jdbc.sql("SELECT pg_backend_pid()").query(Integer.class).single();
		});
		assertThat(pidWithout).isEqualTo(pidWithClub);

		// Also outside of any transaction (auto-commit) the setting is gone.
		assertThat(jdbc.sql("SELECT count(*) FROM club_counter").query(Long.class).single()).isZero();
		assertThat(jdbc.sql("SELECT current_setting('app.club_id', true)").query(String.class).single()).isEmpty();
	}

	@Test
	void repositoriesRequireATransaction() {
		assertThatThrownBy(() -> TenantContext.callAs(clubA, () -> clubs.findCurrent()))
			.isInstanceOf(IllegalTransactionStateException.class);
	}

	@Test
	void clubCannotChangeInsideATransaction() {
		assertThatThrownBy(() -> TenantContext.callAs(clubA,
				() -> tx.execute(s -> TenantContext.callAs(clubB, () -> 1))))
			.isInstanceOf(IllegalStateException.class);
	}

	private UUID newClub(String prefix) {
		return platformDb.jdbc()
			.sql("INSERT INTO club (code, name) VALUES (?, ?) RETURNING id")
			.params(prefix + "-" + UUID.randomUUID().toString().substring(0, 8), prefix)
			.query(UUID.class)
			.single();
	}

}
