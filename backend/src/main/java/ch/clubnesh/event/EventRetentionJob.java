package ch.clubnesh.event;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;

/**
 * Daily: removes the helpers' personal data of events that ended more than {@code clubnesh.events.retention-days}
 * (default 90) ago, club by club (design decision 8).
 */
@Component
@ConditionalOnProperty(name = "clubnesh.jobs.event-retention", havingValue = "true", matchIfMissing = true)
class EventRetentionJob {

	private static final Logger LOG = LoggerFactory.getLogger(EventRetentionJob.class);

	private final PlatformDb platform;
	private final EventSignups signups;

	EventRetentionJob(PlatformDb platform, EventSignups signups) {
		this.platform = platform;
		this.signups = signups;
	}

	@Scheduled(cron = "0 0 3 * * *", zone = "Europe/Zurich")
	void run() {
		for (UUID club : platform.jdbc().sql("SELECT id FROM club").query(UUID.class).list()) {
			try {
				int purged = TenantContext.callAs(club, signups::purgeExpired);
				if (purged > 0) {
					LOG.info("Removed helper data of {} events of club {}", purged, club);
				}
			}
			catch (RuntimeException e) {
				LOG.error("Removing helper data of club {} failed", club, e);
			}
		}
	}

}
