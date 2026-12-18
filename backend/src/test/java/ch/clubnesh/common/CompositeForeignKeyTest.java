package ch.clubnesh.common;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import ch.clubnesh.support.IntegrationTest;

/** Task 5.1: a row cannot point to a row of another club, even when written without row-level security. */
class CompositeForeignKeyTest extends IntegrationTest {

	@Test
	void membershipCannotReferenceAGroupOfAnotherClub() {
		UUID a = createClub("verein-a");
		UUID b = createClub("verein-b");
		UUID memberA = superuser().sql("INSERT INTO member (club_id, number, last_name) VALUES (?, 1, 'Muster') RETURNING id")
			.param(a).query(UUID.class).single();
		UUID groupB = superuser().sql("INSERT INTO training_group (club_id, name) VALUES (?, 'U12') RETURNING id")
			.param(b).query(UUID.class).single();

		assertThatThrownBy(() -> superuser().sql("""
				INSERT INTO group_membership (club_id, group_id, member_id, valid_from) VALUES (?, ?, ?, current_date)""")
			.params(a, groupB, memberA).update())
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("group_membership_club_id_group_id_fkey");
		assertThatThrownBy(() -> superuser().sql("""
				INSERT INTO guardian (club_id, member_id, position, linked_member_id) VALUES (?, ?, 1, ?)""")
			.params(b, memberA, memberA).update())
			.isInstanceOf(DataIntegrityViolationException.class);
	}

}
