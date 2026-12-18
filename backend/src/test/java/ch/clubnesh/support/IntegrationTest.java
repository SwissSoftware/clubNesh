package ch.clubnesh.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import ch.clubnesh.TestcontainersConfiguration;
import ch.clubnesh.auth.PasswordService;
import ch.clubnesh.auth.Role;
import ch.clubnesh.common.PlatformDb;

/**
 * Full application against PostgreSQL (Testcontainers) with a controllable clock. {@link #jdbc} connects as
 * {@code clubnesh_app} (row-level security applies), {@link #platformDb} as {@code clubnesh_platform}, and
 * {@link #superuser()} bypasses everything for setup and checks. Every test starts without clubs and users.
 */
@SpringBootTest(properties = { "clubnesh.mail.scheduler-enabled=false", "clubnesh.jobs.inline=true",
		"clubnesh.export-dir=target/test-exports" })
@AutoConfigureMockMvc
@Import({ TestcontainersConfiguration.class, IntegrationTest.TestBeans.class })
public abstract class IntegrationTest {

	public static final String PASSWORD = "Geheimes-Passwort-1";

	@TestConfiguration(proxyBeanMethods = false)
	static class TestBeans {

		@Bean
		@Primary
		MutableClock mutableClock() {
			return new MutableClock();
		}

		@Bean
		@Primary
		RecordingMailSender recordingMailSender() {
			return new RecordingMailSender();
		}

	}

	@Autowired
	protected MockMvc mvc;

	@Autowired
	protected JdbcClient jdbc;

	@Autowired
	protected PlatformDb platformDb;

	@Autowired
	protected MutableClock clock;

	@Autowired
	protected PasswordService passwords;

	@Autowired
	protected RecordingMailSender mails;

	@Autowired
	protected ch.clubnesh.mail.MailOutbox outbox;

	@Autowired
	protected ch.clubnesh.mail.MailQuota mailQuota;

	@Autowired
	private PostgreSQLContainer postgres;

	private JdbcClient superuser;

	@BeforeEach
	void resetDatabase() {
		clock.reset();
		superuser().sql("DELETE FROM club").update();
		superuser().sql("DELETE FROM app_user").update();
		superuser().sql("DELETE FROM login_attempt").update();
		superuser().sql("DELETE FROM mail_outbox").update();
		mails.reset();
		mailQuota.reset();
		outbox.sleeper(d -> {
		});
	}

	/** Sends all queued mails now (the scheduler is off in tests) and returns what was sent. */
	protected java.util.List<RecordingMailSender.Sent> deliverMails() {
		while (outbox.sendPending() > 0) {
			// next batch
		}
		return mails.sent();
	}

	/** Connection as the container's superuser, for setup and checks that must see all clubs. */
	protected JdbcClient superuser() {
		if (superuser == null) {
			superuser = JdbcClient.create(new SimpleDriverDataSource(new org.postgresql.Driver(), postgres.getJdbcUrl(),
					postgres.getUsername(), postgres.getPassword()));
		}
		return superuser;
	}

	protected UUID createClub(String code) {
		return superuser().sql("INSERT INTO club (code, name) VALUES (?, ?) RETURNING id")
			.params(code, "Verein " + code)
			.query(UUID.class)
			.single();
	}

	/** A user with password {@link #PASSWORD} and the given roles in {@code club} (may be null). */
	protected UUID createUser(String email, UUID club, Role... roles) {
		UUID id = superuser().sql("INSERT INTO app_user (email, display_name, password_hash) VALUES (?, ?, ?) RETURNING id")
			.params(email, email.substring(0, email.indexOf('@')), passwords.hashNew(PASSWORD))
			.query(UUID.class)
			.single();
		for (Role role : roles) {
			grant(id, club, role);
		}
		return id;
	}

	protected void grant(UUID user, UUID club, Role role) {
		superuser().sql("INSERT INTO user_club_role (club_id, user_id, role) VALUES (?, ?, ?)")
			.params(club, user, role.name())
			.update();
	}

	protected UUID createPlatformOperator(String email) {
		UUID id = createUser(email, null);
		superuser().sql("UPDATE app_user SET platform_operator = true WHERE id = ?").param(id).update();
		return id;
	}

	/** Logs in with {@link #PASSWORD} and returns the token. */
	protected String login(String email) throws Exception {
		String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content(json("email", email, "password", PASSWORD)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return JsonPath.read(body, "$.token");
	}

	/** Adds the bearer token and, if {@code club} is not null, the club header. */
	protected static <B extends AbstractMockHttpServletRequestBuilder<B>> B as(B request, String token, UUID club) {
		request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
		if (club != null) {
			request.header("X-Club-Id", club.toString());
		}
		return request;
	}

	/** Builds a flat JSON object from key/value pairs; values are strings unless null, Boolean or Number. */
	protected static String json(Object... keyValues) {
		var sb = new StringBuilder("{");
		for (int i = 0; i < keyValues.length; i += 2) {
			if (i > 0) {
				sb.append(',');
			}
			Object v = keyValues[i + 1];
			sb.append('"').append(keyValues[i]).append("\":");
			sb.append(v == null || v instanceof Boolean || v instanceof Number ? String.valueOf(v)
					: "\"" + String.valueOf(v).replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
		}
		return sb.append('}').toString();
	}

}
