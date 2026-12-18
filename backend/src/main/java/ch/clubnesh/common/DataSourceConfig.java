package ch.clubnesh.common;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import com.zaxxer.hikari.HikariDataSource;

/**
 * The two runtime connection pools (design decision 2): the primary one as {@code clubnesh_app} for everything inside
 * a club, and a small one as {@code clubnesh_platform} for the platform operator and the login before a club is
 * chosen. Flyway connects on its own as {@code clubnesh_owner} ({@code spring.flyway.user}).
 */
@Configuration(proxyBeanMethods = false)
class DataSourceConfig {

	@Bean
	@Primary
	@ConfigurationProperties("spring.datasource.hikari")
	HikariDataSource dataSource(DataSourceProperties properties) {
		HikariDataSource ds = properties.initializeDataSourceBuilder().type(HikariDataSource.class).build();
		ds.setPoolName("clubnesh-app");
		return ds;
	}

	/** Every transaction on the club connections starts with the current club (see {@link TenantTransactionManager}). */
	@Bean
	TenantTransactionManager transactionManager(DataSource dataSource) {
		return new TenantTransactionManager(dataSource);
	}

	@Bean
	PlatformDb platformDb(DataSourceProperties properties, @Value("${clubnesh.db.platform-user}") String user,
			@Value("${clubnesh.db.platform-password}") String password) {
		var ds = new HikariDataSource();
		ds.setJdbcUrl(properties.determineUrl());
		ds.setUsername(user);
		ds.setPassword(password);
		ds.setMaximumPoolSize(4);
		ds.setPoolName("clubnesh-platform");
		return new PlatformDb(ds);
	}

	/** Exposed for tests and the health check only; use {@link PlatformDb} in code. */
	@Bean
	DataSource platformDataSource(PlatformDb platformDb) {
		return platformDb.dataSource();
	}

}
