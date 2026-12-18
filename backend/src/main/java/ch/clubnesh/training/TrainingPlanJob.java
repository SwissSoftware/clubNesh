package ch.clubnesh.training;

import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ch.clubnesh.common.PlatformDb;
import ch.clubnesh.common.TenantContext;

/** Nightly: extends all series of every club to the 12-month horizon (design decision 5). */
@Component
@ConditionalOnProperty(name = "clubnesh.jobs.training-plan", havingValue = "true", matchIfMissing = true)
class TrainingPlanJob {

	private static final Logger LOG = LoggerFactory.getLogger(TrainingPlanJob.class);

	private final PlatformDb platform;
	private final TrainingService trainings;
	private final TransactionTemplate tx;

	TrainingPlanJob(PlatformDb platform, TrainingService trainings, PlatformTransactionManager transactionManager) {
		this.platform = platform;
		this.trainings = trainings;
		this.tx = new TransactionTemplate(transactionManager);
	}

	@Scheduled(cron = "0 30 2 * * *", zone = "Europe/Zurich")
	void run() {
		for (UUID club : platform.jdbc().sql("SELECT id FROM club").query(UUID.class).list()) {
			try {
				Integer extended = TenantContext.callAs(club, () -> tx.execute(s -> trainings.extendAll()));
				if (extended != null && extended > 0) {
					LOG.info("Extended {} training series of club {}", extended, club);
				}
			}
			catch (RuntimeException e) {
				LOG.error("Extending the training plan of club {} failed", club, e);
			}
		}
	}

}
