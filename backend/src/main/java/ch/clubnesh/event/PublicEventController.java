package ch.clubnesh.event;

import java.util.UUID;
import java.util.function.Function;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.TenantContext;
import ch.clubnesh.event.EventSignups.PersonalView;
import ch.clubnesh.event.EventSignups.PublicEvent;
import ch.clubnesh.event.EventSignups.SignupRequest;
import ch.clubnesh.event.EventSignups.SignupResult;
import ch.clubnesh.event.PublicLinks.Kind;
import ch.clubnesh.event.PublicLinks.Link;

/**
 * Public event page and personal link, without login (design decision 3): the token is resolved to its club on the
 * platform connections, then everything runs for that club under row-level security. Unknown tokens and drafts get
 * the same 404.
 */
@RestController
@RequestMapping("/api/public")
class PublicEventController {

	private final PublicLinks links;
	private final EventSignups signups;
	private final SignupRateLimiter rateLimiter;

	PublicEventController(PublicLinks links, EventSignups signups, SignupRateLimiter rateLimiter) {
		this.links = links;
		this.signups = signups;
		this.rateLimiter = rateLimiter;
	}

	@GetMapping("/events/{token}")
	PublicEvent event(@PathVariable String token) {
		return asEvent(token, signups::publicEvent);
	}

	@GetMapping("/events/{token}/logo")
	ResponseEntity<byte[]> eventLogo(@PathVariable String token) {
		return asEvent(token, id -> {
			signups.requirePublic(id);
			return logo();
		});
	}

	/**
	 * Self-signup. Over the rate limit 429; a filled honeypot gets 202 and nothing is stored (spec "Automatisierte
	 * Massen-Einträge").
	 */
	@PostMapping("/events/{token}/signups")
	ResponseEntity<SignupResult> signup(@PathVariable String token, @RequestBody SignupRequest body,
			HttpServletRequest request) {
		if (!rateLimiter.tryAcquire(request.getRemoteAddr())) {
			throw ApiException.of(HttpStatus.TOO_MANY_REQUESTS, "error.event.signup.rateLimit");
		}
		if (body.website() != null && !body.website().isBlank()) {
			return ResponseEntity.status(HttpStatus.ACCEPTED).build();
		}
		return ResponseEntity.status(HttpStatus.CREATED).body(asEvent(token, id -> signups.signup(id, body)));
	}

	@GetMapping("/signups/{token}")
	PersonalView personal(@PathVariable String token) {
		return asPerson(token, signups::personal);
	}

	@GetMapping("/signups/{token}/logo")
	ResponseEntity<byte[]> personalLogo(@PathVariable String token) {
		return asPerson(token, id -> {
			signups.requirePerson(id);
			return logo();
		});
	}

	@DeleteMapping("/signups/{token}")
	PersonalView withdrawAll(@PathVariable String token) {
		return asPerson(token, id -> signups.withdraw(id, null));
	}

	@DeleteMapping("/signups/{token}/shifts/{shiftId}")
	PersonalView withdraw(@PathVariable String token, @PathVariable UUID shiftId) {
		return asPerson(token, id -> signups.withdraw(id, shiftId));
	}

	private ResponseEntity<byte[]> logo() {
		var logo = signups.logo().orElseThrow(() -> ApiException.notFound("logo"));
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(logo.contentType()))
			.cacheControl(CacheControl.noCache())
			.body(logo.bytes());
	}

	private <T> T asEvent(String token, Function<UUID, T> action) {
		Link link = links.resolve(Kind.EVENT, token).orElseThrow(() -> ApiException.notFound("event"));
		return TenantContext.callAs(link.clubId(), () -> action.apply(link.targetId()));
	}

	private <T> T asPerson(String token, Function<UUID, T> action) {
		Link link = links.resolve(Kind.PERSON, token).orElseThrow(() -> ApiException.notFound("signup"));
		return TenantContext.callAs(link.clubId(), () -> action.apply(link.targetId()));
	}

}
