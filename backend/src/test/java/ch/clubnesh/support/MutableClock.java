package ch.clubnesh.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/** A clock tests can move; starts at a fixed instant. */
public class MutableClock extends Clock {

	public static final Instant START = Instant.parse("2027-01-10T09:00:00Z");

	private volatile Instant now = START;
	private final ZoneId zone = ZoneId.of("Europe/Zurich");

	@Override
	public ZoneId getZone() {
		return zone;
	}

	@Override
	public Clock withZone(ZoneId zone) {
		throw new UnsupportedOperationException();
	}

	@Override
	public Instant instant() {
		return now;
	}

	public void advance(Duration duration) {
		now = now.plus(duration);
	}

	public void set(Instant instant) {
		now = instant;
	}

	public void reset() {
		now = START;
	}

}
