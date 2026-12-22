package ch.clubnesh.common;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gapless counters per club (design decision 7), e.g. invoice and member numbers. {@link #take} locks the counter row
 * until the transaction ends, so concurrent transactions get consecutive numbers without gaps or duplicates.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class Counters {

	public static final String INVOICE = "invoice";
	public static final String MEMBER = "member";

	private final JdbcClient jdbc;

	Counters(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Takes the next number; a new counter starts at 1. */
	public long take(String name) {
		ensure(name);
		long value = jdbc.sql("SELECT next_value FROM club_counter WHERE name = ? FOR UPDATE")
			.param(name)
			.query(Long.class)
			.single();
		jdbc.sql("UPDATE club_counter SET next_value = ?, highest_issued = ? WHERE name = ?")
			.params(value + 1, value, name)
			.update();
		return value;
	}

	/** The number the next {@link #take} returns. */
	public long peek(String name) {
		return jdbc.sql("SELECT next_value FROM club_counter WHERE name = ?").param(name).query(Long.class).optional()
			.orElse(1L);
	}

	/** Highest number taken so far, or 0. */
	public long highestIssued(String name) {
		return jdbc.sql("SELECT coalesce(highest_issued, 0) FROM club_counter WHERE name = ?")
			.param(name)
			.query(Long.class)
			.optional()
			.orElse(0L);
	}

	/**
	 * Sets the next number, e.g. to continue Clubdesk's invoice numbers. It must be above every number taken so far
	 * (spec club-tenancy, "Nummernkreis für Rechnungen").
	 */
	public void setNext(String name, long next) {
		ensure(name);
		long highest = jdbc.sql("SELECT coalesce(highest_issued, 0) FROM club_counter WHERE name = ? FOR UPDATE")
			.param(name)
			.query(Long.class)
			.single();
		if (next <= highest || next <= 0) {
			throw ApiException.of(HttpStatus.BAD_REQUEST, "error.counter.tooLow", highest)
				.field("nextNumber", "error.counter.tooLow", highest);
		}
		jdbc.sql("UPDATE club_counter SET next_value = ? WHERE name = ?").params(next, name).update();
	}

	/**
	 * Marks {@code highest} as taken, e.g. after importing Clubdesk invoices (spec invoice-import, "Nummernkreis nach
	 * dem Import"). Only raises: the highest number becomes at least {@code highest}, the next number at least
	 * {@code highest + 1}. {@link #setNext} then rejects every value up to {@code highest}.
	 */
	public void raiseTo(String name, long highest) {
		ensure(name);
		jdbc.sql("SELECT next_value FROM club_counter WHERE name = ? FOR UPDATE").param(name).query(Long.class).single();
		jdbc.sql("""
				UPDATE club_counter SET highest_issued = greatest(coalesce(highest_issued, 0), ?),
				    next_value = greatest(next_value, ?)
				WHERE name = ?""")
			.params(highest, highest + 1, name)
			.update();
	}

	private void ensure(String name) {
		jdbc.sql("""
				INSERT INTO club_counter (club_id, name, next_value) VALUES (app_club_id(), ?, 1)
				ON CONFLICT (club_id, name) DO NOTHING""")
			.param(name)
			.update();
	}

}
