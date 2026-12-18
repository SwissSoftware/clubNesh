package ch.clubnesh.club;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import ch.clubnesh.club.ClubSettingsService.Settings;
import ch.clubnesh.club.PaymentAccountService.Account;
import ch.clubnesh.common.ApiException;
import ch.clubnesh.common.Counters;

/** Club settings (spec club-tenancy). The admin changes them; every role of the club may read them. */
@RestController
@RequestMapping("/api/club")
class ClubSettingsController {

	private final ClubSettingsService settings;
	private final PaymentAccountService accounts;
	private final Counters counters;

	ClubSettingsController(ClubSettingsService settings, PaymentAccountService accounts, Counters counters) {
		this.settings = settings;
		this.accounts = accounts;
		this.counters = counters;
	}

	@GetMapping("/settings")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	Settings get() {
		return settings.get();
	}

	@PutMapping("/settings")
	@PreAuthorize("hasRole('ADMIN')")
	Settings update(@RequestBody Settings body) {
		return settings.update(body);
	}

	@PutMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> uploadLogo(@RequestParam("file") MultipartFile file) throws IOException {
		settings.setLogo(file.getBytes());
		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/logo")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> deleteLogo() {
		settings.deleteLogo();
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/logo")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	ResponseEntity<byte[]> logo() {
		var logo = settings.logo().orElseThrow(() -> ApiException.notFound("logo"));
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(logo.contentType()))
			.cacheControl(CacheControl.noCache())
			.body(logo.bytes());
	}

	@GetMapping("/accounts")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	List<Account> accounts() {
		return accounts.list();
	}

	@PostMapping("/accounts")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Account> createAccount(@RequestBody Account account) {
		return ResponseEntity.status(HttpStatus.CREATED).body(accounts.create(account));
	}

	@PutMapping("/accounts/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	Account updateAccount(@PathVariable UUID id, @RequestBody Account account) {
		return accounts.update(id, account);
	}

	@DeleteMapping("/accounts/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> deleteAccount(@PathVariable UUID id) {
		accounts.delete(id);
		return ResponseEntity.noContent().build();
	}

	record InvoiceNumber(long nextNumber, long highestIssued) {
	}

	@GetMapping("/invoice-number")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
	@Transactional(readOnly = true)
	InvoiceNumber invoiceNumber() {
		return new InvoiceNumber(counters.peek(Counters.INVOICE), counters.highestIssued(Counters.INVOICE));
	}

	@PutMapping("/invoice-number")
	@PreAuthorize("hasRole('ADMIN')")
	@Transactional
	InvoiceNumber setInvoiceNumber(@RequestBody InvoiceNumber body) {
		counters.setNext(Counters.INVOICE, body.nextNumber());
		return invoiceNumber();
	}

}
