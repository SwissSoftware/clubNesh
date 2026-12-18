package ch.clubnesh.common;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Swiss time for all clubs; tests replace the clock. */
@Configuration(proxyBeanMethods = false)
class TimeConfig {

	static final ZoneId ZURICH = ZoneId.of("Europe/Zurich");

	@Bean
	Clock clock() {
		return Clock.system(ZURICH);
	}

}
