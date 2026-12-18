package ch.clubnesh.club;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;

import ch.clubnesh.support.IntegrationTest;

/** Task 2.1: migrations as owner, runtime as app, platform actions as platform (design decision 2). */
class DatabaseRolesTest extends IntegrationTest {

	@Test
	void eachConnectionUsesItsRole() {
		assertThat(jdbc.sql("SELECT current_user").query(String.class).single()).isEqualTo("clubnesh_app");
		assertThat(platformDb.jdbc().sql("SELECT current_user").query(String.class).single())
			.isEqualTo("clubnesh_platform");
		assertThat(superuser().sql("SELECT DISTINCT installed_by FROM flyway_schema_history").query(String.class).list())
			.containsExactly("clubnesh_owner");
		assertThat(superuser().sql("SELECT tableowner FROM pg_tables WHERE tablename = 'club'").query(String.class)
			.single()).isEqualTo("clubnesh_owner");
	}

	@Test
	void runtimeRolesCannotBypassRowLevelSecurity() {
		assertThat(superuser().sql("""
				SELECT count(*) FROM pg_roles
				WHERE rolname IN ('clubnesh_owner', 'clubnesh_app', 'clubnesh_platform')
				  AND (rolsuper OR rolbypassrls)""").query(Long.class).single()).isZero();
	}

	@Test
	void onlyThePlatformCreatesClubs() {
		String code = "rollenverein";
		assertThatThrownBy(() -> jdbc.sql("INSERT INTO club (code, name) VALUES (?, 'X')").param(code).update())
			.isInstanceOf(DataAccessException.class)
			.rootCause()
			.hasMessageContaining("permission denied for table club");

		platformDb.jdbc().sql("INSERT INTO club (code, name) VALUES (?, 'Rollenverein')").param(code).update();

		// Without app.club_id the runtime role sees no club at all.
		assertThat(jdbc.sql("SELECT count(*) FROM club").query(Long.class).single()).isZero();
		assertThat(platformDb.jdbc().sql("SELECT count(*) FROM club WHERE code = ?").param(code).query(Long.class)
			.single()).isOne();
	}

}
