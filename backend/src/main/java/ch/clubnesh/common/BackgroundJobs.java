package ch.clubnesh.common;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import jakarta.annotation.PreDestroy;

/**
 * Background jobs of clubs (exports, invoice runs) with limited parallelism, so one club cannot occupy the shared
 * instance (design, risk "Ein Verein belastet die Instanz stark"). Each job runs in the club it was started for. With
 * {@code clubnesh.jobs.inline=true} (tests) jobs run in the calling thread.
 */
@Component
public class BackgroundJobs {

	private final TaskExecutor executor;

	BackgroundJobs(@Value("${clubnesh.jobs.inline:false}") boolean inline,
			@Value("${clubnesh.jobs.threads:2}") int threads) {
		if (inline) {
			executor = new SyncTaskExecutor();
		}
		else {
			var pool = new ThreadPoolTaskExecutor();
			pool.setCorePoolSize(threads);
			pool.setMaxPoolSize(threads);
			pool.setQueueCapacity(1000);
			pool.setThreadNamePrefix("job-");
			pool.initialize();
			executor = pool;
		}
	}

	/** Runs {@code job} for {@code clubId} in the background. */
	public void submit(UUID clubId, Runnable job) {
		executor.execute(() -> TenantContext.runAs(clubId, job));
	}

	@PreDestroy
	void shutdown() {
		if (executor instanceof ThreadPoolTaskExecutor pool) {
			pool.shutdown();
		}
	}

}
