package ch.clubnesh;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

/**
 * PostgreSQL 17 with the same roles as the development database ({@code deploy/dev-initdb/01-roles.sql}). The
 * application connects with its three roles, not with the container's superuser, so row-level security is tested
 * as in production.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	@Bean
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine")).withDatabaseName("clubnesh")
			.withCopyFileToContainer(MountableFile.forHostPath("../deploy/dev-initdb/01-roles.sql"),
					"/docker-entrypoint-initdb.d/01-roles.sql");
	}

	@Bean
	DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
		return registry -> registry.add("clubnesh.db.url", postgres::getJdbcUrl);
	}

}
