package ch.clubnesh.club;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The current club's own row. Like every repository on the club connections it requires a running transaction
 * ({@code MANDATORY}): only a transaction carries {@code app.club_id}, so code without one would see nothing.
 */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class ClubRepository {

	private final JdbcClient jdbc;

	ClubRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** The club of the current context, if any (row-level security hides all others). */
	public Optional<ClubRow> findCurrent() {
		return jdbc.sql("SELECT id, code, name FROM club").query(ClubRow.class).optional();
	}

	public record ClubRow(UUID id, String code, String name) {
	}

}
