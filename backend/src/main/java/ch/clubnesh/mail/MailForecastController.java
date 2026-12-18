package ch.clubnesh.mail;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Forecast before sending an invoice run or reminders (spec mail-delivery, "Versandprognose vor dem Versand"). Only
 * the forecast, no usage numbers of the instance, so a club learns nothing about the mail volume of other clubs.
 */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
class MailForecastController {

	private final MailQuota quota;

	MailForecastController(MailQuota quota) {
		this.quota = quota;
	}

	@GetMapping("/api/mail/forecast")
	MailQuota.Forecast forecast(@RequestParam int count) {
		return quota.forecast(count);
	}

}
