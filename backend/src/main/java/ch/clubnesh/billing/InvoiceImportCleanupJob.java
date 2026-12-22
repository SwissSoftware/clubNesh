package ch.clubnesh.billing;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;

/**
 * Hourly: removes uploaded invoice exports that were neither confirmed nor discarded within 24 hours, club by club
 * (change import-clubdesk-invoices, risk "Personendaten der hochgeladenen Datei bleiben liegen").
 */
@Component
@ConditionalOnProperty(name = "clubnesh.jobs.invoice-import-cleanup", havingValue = "true", matchIfMissing = true)
class InvoiceImportCleanupJob {

	private static final Logger LOG = LoggerFactory.getLogger(InvoiceImportCleanupJob.class);

	private final PlatformDb platform;
	private final InvoiceImportService imports;

	InvoiceImportCleanupJob(PlatformDb platform, InvoiceImportService imports) {
		this.platform = platform;
		this.imports = imports;
	}

	@Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT10M")
	void run() {
		for (UUID club : platform.jdbc().sql("SELECT id FROM club").query(UUID.class).list()) {
			try {
				int purged = TenantContext.callAs(club, imports::purgeExpiredContent);
				if (purged > 0) {
					LOG.info("Removed {} expired invoice import files of club {}", purged, club);
				}
			}
			catch (RuntimeException e) {
				LOG.error("Removing expired invoice import files of club {} failed", club, e);
			}
		}
	}

}
