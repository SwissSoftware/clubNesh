package ch.clubnesh.common;

import java.util.List;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;

import ch.clubnesh.auth.TokenAuthenticationFilter;

/** OpenAPI document of the API (task 10.3), written to {@code docs/api/openapi.json} by {@code OpenApiTest}. */
@Configuration
@OpenAPIDefinition(info = @Info(title = "ClubNesh API", version = "v1"),
		security = @SecurityRequirement(name = "bearer"))
@SecurityScheme(name = "bearer", type = SecuritySchemeType.HTTP, scheme = "bearer")
public class OpenApiConfig {

	/** Endpoints without login or without club. */
	private static final Set<String> WITHOUT_CLUB = Set.of("/api/auth/login", "/api/auth/logout", "/api/me");

	/** Documents the security exceptions and the {@code X-Club-Id} header of club endpoints. */
	@Bean
	OpenApiCustomizer clubHeader() {
		return api -> api.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
			if (path.equals("/api/auth/login") || path.equals("/api/auth/password-reset") || path.startsWith("/api/auth/tokens")
					|| path.startsWith("/api/exports/download") || path.startsWith("/api/public/")) {
				operation.setSecurity(List.of());
			}
			if (WITHOUT_CLUB.contains(path) || path.startsWith("/api/auth") || path.startsWith("/api/platform")
					|| path.startsWith("/api/exports/download") || path.startsWith("/api/public/")) {
				return;
			}
			operation.addParametersItem(new HeaderParameter().name(TokenAuthenticationFilter.CLUB_HEADER)
				.required(true)
				.description("ID of the active club; the user needs a role there.")
				.schema(new StringSchema().format("uuid")));
		}));
	}

}
