package ch.clubnesh.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import ch.clubnesh.auth.TokenAuthenticationFilter;
import ch.clubnesh.support.IntegrationTest;
import io.swagger.parser.OpenAPIParser;

/** Task 10.3: validates the generated OpenAPI document and writes it to {@code docs/api/openapi.json}. */
class OpenApiTest extends IntegrationTest {

	@Test
	void generatedSpecIsValidAndDocumentsTheApi() throws Exception {
		String spec = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();

		var result = new OpenAPIParser().readContents(spec, null, null);
		assertThat(result.getMessages()).isEmpty();
		var api = result.getOpenAPI();
		assertThat(api.getPaths()).containsKeys("/api/auth/login", "/api/auth/logout", "/api/me");
		assertThat(api.getPaths()).containsKeys("/api/members", "/api/members/{id}", "/api/households",
				"/api/custom-fields");
		assertThat(api.getPaths()).containsKeys("/api/trainings/{id}/attendance",
				"/api/trainings/{id}/attendance/{memberId}", "/api/groups/{groupId}/attendance-report",
				"/api/groups/{groupId}/attendance-export");
		assertThat(api.getPaths()).containsKeys("/api/fees", "/api/fees/preview", "/api/fees/packages",
				"/api/invoice-runs", "/api/invoice-runs/{id}/issue", "/api/invoice-runs/{id}/pdf", "/api/invoices",
				"/api/invoices/{id}", "/api/invoices/{id}/pdf", "/api/invoices/{id}/cancel");
		assertThat(api.getPaths()).containsKeys("/api/payments/import", "/api/payments/import/preview",
				"/api/payment-imports", "/api/payment-imports/{id}/undo", "/api/payments",
				"/api/payments/{id}/suggestions", "/api/payments/{id}/allocations", "/api/payments/manual",
				"/api/open-items", "/api/reminders", "/api/reminders/batches/{batchId}/pdf");
		assertThat(api.getPaths()).containsKeys("/api/invoice-imports", "/api/invoice-imports/{id}",
				"/api/invoice-imports/{id}/preview", "/api/invoice-imports/{id}/confirm",
				"/api/invoice-imports/{id}/undo");
		assertThat(api.getPaths().get("/api/invoice-imports").getPost().getRequestBody().getContent())
			.containsKey("multipart/form-data");
		assertThat(api.getPaths()).containsKeys("/api/events", "/api/events/{id}", "/api/events/{id}/signups.csv",
				"/api/public/events/{token}", "/api/public/events/{token}/signups", "/api/public/signups/{token}");
		assertThat(api.getPaths().get("/api/public/events/{token}").getGet().getSecurity()).isEmpty();
		assertThat(java.util.Objects.requireNonNullElse(
				api.getPaths().get("/api/public/events/{token}").getGet().getParameters(),
				java.util.List.<io.swagger.v3.oas.models.parameters.Parameter>of()))
			.noneSatisfy(p -> assertThat(p.getName()).isEqualTo(TokenAuthenticationFilter.CLUB_HEADER));
		assertThat(api.getPaths().get("/api/members/{id}").getDelete()).isNotNull();
		assertThat(api.getComponents().getSecuritySchemes()).containsKey("bearer");
		assertThat(api.getPaths().get("/api/auth/login").getPost().getSecurity()).isEmpty();
		assertThat(api.getPaths().get("/api/invoices").getGet().getParameters())
			.anySatisfy(p -> assertThat(p.getName()).isEqualTo(TokenAuthenticationFilter.CLUB_HEADER));
		assertThat(java.util.Objects.requireNonNullElse(api.getPaths().get("/api/me").getGet().getParameters(),
				java.util.List.<io.swagger.v3.oas.models.parameters.Parameter>of()))
			.noneSatisfy(p -> assertThat(p.getName()).isEqualTo(TokenAuthenticationFilter.CLUB_HEADER));

		Path docs = Path.of("../docs/api");
		Files.createDirectories(docs);
		Files.writeString(docs.resolve("openapi.json"), spec);
	}

}
