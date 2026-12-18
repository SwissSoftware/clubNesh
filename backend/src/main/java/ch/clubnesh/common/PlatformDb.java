package ch.clubnesh.common;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.zaxxer.hikari.HikariDataSource;

/**
 * Connections as {@code clubnesh_platform} (design decision 2). This role may only touch the platform tables
 * ({@code club}, {@code app_user}, {@code user_club_role}, {@code session}) and the club deletion function; it never
 * sees members, attendance or invoices. Not a {@code JdbcTemplate} bean on purpose, so the auto-configured
 * {@code JdbcClient} keeps using the club connections.
 */
public final class PlatformDb implements AutoCloseable {

	private final HikariDataSource dataSource;
	private final JdbcClient jdbc;
	private final TransactionTemplate tx;

	PlatformDb(HikariDataSource dataSource) {
		this.dataSource = dataSource;
		this.jdbc = JdbcClient.create(dataSource);
		this.tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
	}

	public JdbcClient jdbc() {
		return jdbc;
	}

	/** Transactions on the platform connections. */
	public TransactionTemplate tx() {
		return tx;
	}

	HikariDataSource dataSource() {
		return dataSource;
	}

	@Override
	public void close() {
		dataSource.close();
	}

}
