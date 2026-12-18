package ch.clubnesh.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

import ch.clubnesh.support.IntegrationTest;

/**
 * Task 2.3 (design decision 2, risk "RLS-Policy fehlt"): every table with {@code club_id} has row-level security
 * enabled and forced, and a policy for {@code clubnesh_app} for all commands with {@code USING} and {@code WITH CHECK}
 * on {@code app_club_id()}. Views with {@code club_id} must run with the caller's rights ({@code security_invoker}),
 * otherwise they would read past row-level security as their owner.
 */
class RlsCoverageTest extends IntegrationTest {

	private static final String CHECK = """
			WITH tenant_tables AS (
			    SELECT c.oid, c.relname, c.relkind, c.relrowsecurity, c.relforcerowsecurity, c.reloptions
			    FROM pg_class c
			    JOIN pg_namespace n ON n.oid = c.relnamespace
			    WHERE n.nspname = 'public'
			      AND c.relkind IN ('r', 'p', 'v')
			      AND (c.relname = 'club' OR EXISTS (
			          SELECT 1 FROM pg_attribute a
			          WHERE a.attrelid = c.oid AND a.attname = 'club_id' AND NOT a.attisdropped))
			)
			SELECT t.relname || ': ' || CASE
			         WHEN t.relkind = 'v' THEN 'view without security_invoker'
			         WHEN NOT t.relrowsecurity THEN 'row level security not enabled'
			         WHEN NOT t.relforcerowsecurity THEN 'row level security not forced'
			         ELSE 'no policy for clubnesh_app with USING and WITH CHECK on app_club_id()'
			       END
			FROM tenant_tables t
			WHERE CASE
			        WHEN t.relkind = 'v' THEN NOT coalesce('security_invoker=true' = ANY (t.reloptions), false)
			        ELSE NOT t.relrowsecurity OR NOT t.relforcerowsecurity OR NOT EXISTS (
			            SELECT 1 FROM pg_policy p
			            WHERE p.polrelid = t.oid
			              AND p.polcmd = '*'
			              AND p.polpermissive
			              AND (SELECT oid FROM pg_roles WHERE rolname = 'clubnesh_app') = ANY (p.polroles)
			              AND pg_get_expr(p.polqual, p.polrelid) LIKE '%app_club_id()%'
			              AND pg_get_expr(p.polwithcheck, p.polrelid) LIKE '%app_club_id()%')
			      END
			ORDER BY 1""";

	/** Problems of all club tables; empty when every one is protected. */
	static List<String> violations(JdbcClient jdbc) {
		return jdbc.sql(CHECK).query(String.class).list();
	}

	@Test
	void everyClubTableIsProtected() {
		assertThat(violations(superuser())).isEmpty();
	}

	@Test
	void unprotectedTableFails() {
		JdbcClient db = superuser();
		db.sql("CREATE TABLE rls_probe_unprotected (id int, club_id uuid)").update();
		db.sql("CREATE TABLE rls_probe_not_forced (id int, club_id uuid)").update();
		db.sql("ALTER TABLE rls_probe_not_forced ENABLE ROW LEVEL SECURITY").update();
		db.sql("CREATE TABLE rls_probe_no_check (id int, club_id uuid)").update();
		db.sql("ALTER TABLE rls_probe_no_check ENABLE ROW LEVEL SECURITY").update();
		db.sql("ALTER TABLE rls_probe_no_check FORCE ROW LEVEL SECURITY").update();
		db.sql("CREATE POLICY p ON rls_probe_no_check TO clubnesh_app USING (club_id = app_club_id())").update();
		db.sql("CREATE VIEW rls_probe_view AS SELECT club_id FROM club_counter").update();
		try {
			assertThat(violations(db)).containsExactly(
					"rls_probe_no_check: no policy for clubnesh_app with USING and WITH CHECK on app_club_id()",
					"rls_probe_not_forced: row level security not forced",
					"rls_probe_unprotected: row level security not enabled",
					"rls_probe_view: view without security_invoker");
		}
		finally {
			db.sql("DROP VIEW rls_probe_view").update();
			db.sql("DROP TABLE rls_probe_unprotected, rls_probe_not_forced, rls_probe_no_check").update();
		}
	}

}
