package ch.clubnesh;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySourcesPropertyResolver;
import org.springframework.core.io.ClassPathResource;

class ServerPortConfigurationTest {

	@Test
	void defaultsToPort8090() throws IOException {
		assertEquals("8090", serverPort(Map.of()));
	}

	@Test
	void canOverridePortWithEnvironmentVariable() throws IOException {
		assertEquals("8091", serverPort(Map.of("CLUBNESH_PORT", "8091")));
	}

	private String serverPort(Map<String, Object> environment) throws IOException {
		var propertySources = new MutablePropertySources();
		var yaml = new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"));
		propertySources.addLast(yaml.getFirst());
		propertySources.addFirst(new MapPropertySource("test-environment", environment));
		var resolver = new PropertySourcesPropertyResolver(propertySources);
		return resolver.resolveRequiredPlaceholders(resolver.getProperty("server.port"));
	}
}