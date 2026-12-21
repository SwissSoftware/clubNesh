package ch.clubnesh.auth;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import jakarta.servlet.DispatcherType;

import ch.clubnesh.common.Problems;
import ch.clubnesh.common.Texts;

/**
 * Bearer tokens, no cookies. Roles are checked per method with {@code @PreAuthorize} (design decision 4); this chain
 * only separates public, platform and authenticated routes.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, SessionService sessions, Texts texts) throws Exception {
		http.csrf(csrf -> csrf.disable())
			.cors(Customizer.withDefaults())
			.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.httpBasic(b -> b.disable())
			.formLogin(f -> f.disable())
			.logout(l -> l.disable())
			.addFilterBefore(new TokenAuthenticationFilter(sessions, texts), AnonymousAuthenticationFilter.class)
			.authorizeHttpRequests(routes -> routes
				// The error dispatch only renders the response of an already authorized request.
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/password-reset",
						"/api/auth/tokens/**")
				.permitAll()
				.requestMatchers(HttpMethod.GET, "/api/auth/tokens/**", "/api/exports/download/**").permitAll()
				.requestMatchers("/v3/api-docs/**").permitAll()
				// Public event pages and personal signup links (change add-event-staffing); only token-based access.
				.requestMatchers("/api/public/**").permitAll()
				.requestMatchers("/api/platform/**").hasAuthority(TokenAuthenticationFilter.PLATFORM_AUTHORITY)
				.anyRequest().authenticated())
			.exceptionHandling(e -> e
				.authenticationEntryPoint((req, res, ex) -> Problems.write(res, HttpStatus.UNAUTHORIZED, texts,
						"error.authenticationRequired"))
				.accessDeniedHandler(
						(req, res, ex) -> Problems.write(res, HttpStatus.FORBIDDEN, texts, "error.forbidden")));
		return http.build();
	}

	/** Browser origins allowed to call the API (Expo web dev server on 8081, old Flutter web on 5180; in production the app is same-origin). */
	@Bean
	CorsConfigurationSource corsConfigurationSource(
			@Value("${clubnesh.cors-allowed-origins:http://localhost:8081,http://localhost:5180}") List<String> origins) {
		var config = new CorsConfiguration();
		config.setAllowedOrigins(origins);
		config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
		config.setAllowedHeaders(List.of("*"));
		config.setExposedHeaders(List.of("Content-Disposition"));
		var source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/**", config);
		return source;
	}

}
