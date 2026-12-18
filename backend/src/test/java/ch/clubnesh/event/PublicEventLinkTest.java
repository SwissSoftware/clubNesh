package ch.clubnesh.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.auth.Tokens;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.support.IntegrationTest;

/** Task 1.2: the platform table of public links is only written for the club of the transaction. */
class PublicEventLinkTest extends IntegrationTest {

	@Autowired
	TransactionTemplate tx;

	UUID a;
	UUID b;

	@BeforeEach
	void clubs() {
		a = createClub("link-a");
		b = createClub("link-b");
	}

	private void set(UUID inClub, UUID forClub, String token, UUID target) {
		TenantContext.runAs(inClub, () -> tx.executeWithoutResult(s -> jdbc
			.sql("SELECT set_public_event_link(?, 'EVENT', ?, ?)")
			.params(Tokens.hash(token), forClub, target)
			.query((rs, n) -> 1)
			.list()));
	}

	private long links(UUID club) {
		return superuser().sql("SELECT count(*) FROM public_event_link WHERE club_id = ?").param(club)
			.query(Long.class).single();
	}

	@Test
	void appCannotWriteALinkOfAnotherClub() {
		set(a, a, "token-a", UUID.randomUUID());
		assertThat(links(a)).isEqualTo(1);

		assertThatThrownBy(() -> set(a, b, "token-b", UUID.randomUUID())).isInstanceOf(DataAccessException.class);
		assertThatThrownBy(() -> tx.executeWithoutResult(s -> jdbc
			.sql("SELECT set_public_event_link(?, 'EVENT', ?, ?)")
			.params(Tokens.hash("no-club"), b, UUID.randomUUID()).query((rs, n) -> 1).list()))
			.isInstanceOf(DataAccessException.class);
		assertThat(links(b)).isZero();

		// No direct access to the table.
		assertThatThrownBy(() -> TenantContext.runAs(a, () -> tx.executeWithoutResult(s -> jdbc
			.sql("SELECT count(*) FROM public_event_link").query(Long.class).single())))
			.isInstanceOf(DataAccessException.class);
		// Deleting from another club does nothing.
		Integer deleted = TenantContext.callAs(b, () -> tx.execute(s -> jdbc
			.sql("SELECT delete_public_event_link(ARRAY[?::uuid])")
			.param(superuser().sql("SELECT target_id FROM public_event_link").query(UUID.class).single())
			.query(Integer.class).single()));
		assertThat(deleted).isZero();
		assertThat(links(a)).isEqualTo(1);
	}

	@Test
	void newEventLinkReplacesTheOldOne() {
		UUID event = UUID.randomUUID();
		set(a, a, "old", event);
		set(a, a, "new", event);
		assertThat(superuser().sql("SELECT count(*) FROM public_event_link WHERE token_hash = ?")
			.param(Tokens.hash("old")).query(Long.class).single()).isZero();
		assertThat(links(a)).isEqualTo(1);
	}

	@Test
	void platformReadsAndClubDeletionRemovesTheLinks() {
		UUID target = UUID.randomUUID();
		set(a, a, "token-a", target);
		assertThat(platformDb.jdbc().sql("SELECT club_id FROM public_event_link WHERE token_hash = ?")
			.param(Tokens.hash("token-a")).query(UUID.class).single()).isEqualTo(a);

		platformDb.jdbc().sql("SELECT delete_club(?)").param(a).query(Boolean.class).single();

		assertThat(links(a)).isZero();
	}

}
