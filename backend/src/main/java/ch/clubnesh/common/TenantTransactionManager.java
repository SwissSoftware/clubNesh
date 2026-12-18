package ch.clubnesh.common;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;

import javax.sql.DataSource;

import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionDefinition;

/**
 * Sets {@code app.club_id} for every transaction on the club connections (design decision 2). {@code set_config(...,
 * true)} is the function form of {@code SET LOCAL}: the value ends with the transaction, so a pooled connection never
 * carries a club into the next request. Without a club the value is empty and row-level security returns no rows.
 */
public class TenantTransactionManager extends JdbcTransactionManager {

	private static final long serialVersionUID = 1L;

	public TenantTransactionManager(DataSource dataSource) {
		super(dataSource);
	}

	@Override
	protected void prepareTransactionalConnection(Connection con, TransactionDefinition definition)
			throws SQLException {
		super.prepareTransactionalConnection(con, definition);
		String club = TenantContext.current().map(UUID::toString).orElse("");
		try (var statement = con.prepareStatement("SELECT set_config('app.club_id', ?, true)")) {
			statement.setString(1, club);
			statement.execute();
		}
	}

}
