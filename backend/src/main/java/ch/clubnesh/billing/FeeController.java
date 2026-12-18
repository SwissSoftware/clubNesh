package ch.clubnesh.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.billing.FeeService.FeeRules;
import ch.clubnesh.billing.FeeService.FunctionFeeView;
import ch.clubnesh.billing.FeeService.GroupFeeView;
import ch.clubnesh.billing.FeeService.PackageInput;
import ch.clubnesh.billing.FeeService.PackageView;
import ch.clubnesh.billing.FeeService.Preview;
import ch.clubnesh.billing.FeeService.Settings;

/** Fee rules and the fee preview for treasurer and admin (spec membership-fees). */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER')")
class FeeController {

	private final FeeService fees;

	FeeController(FeeService fees) {
		this.fees = fees;
	}

	@GetMapping("/api/fees")
	FeeRules rules() {
		return fees.rules();
	}

	@PutMapping("/api/fees/settings")
	Settings settings(@RequestBody Settings body) {
		return fees.updateSettings(body);
	}

	record GroupFeeInput(BigDecimal annualFee) {
	}

	@PutMapping("/api/fees/groups/{groupId}")
	GroupFeeView groupFee(@PathVariable UUID groupId, @RequestBody GroupFeeInput body) {
		return fees.setGroupFee(groupId, body.annualFee());
	}

	record FunctionFeeInput(BigDecimal fee) {
	}

	@PutMapping("/api/fees/functions/{functionId}")
	FunctionFeeView functionFee(@PathVariable UUID functionId, @RequestBody FunctionFeeInput body) {
		return fees.setFunctionFee(functionId, body.fee());
	}

	@GetMapping("/api/fees/packages")
	List<PackageView> packages() {
		return fees.packages();
	}

	@PostMapping("/api/fees/packages")
	ResponseEntity<PackageView> createPackage(@RequestBody PackageInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(fees.createPackage(body));
	}

	@PutMapping("/api/fees/packages/{id}")
	PackageView updatePackage(@PathVariable UUID id, @RequestBody PackageInput body) {
		return fees.updatePackage(id, body);
	}

	@DeleteMapping("/api/fees/packages/{id}")
	ResponseEntity<Void> deletePackage(@PathVariable UUID id) {
		fees.deletePackage(id);
		return ResponseEntity.noContent().build();
	}

	record PreviewRequest(LocalDate referenceDate, Set<UUID> groupIds) {
	}

	/** Calculates without storing anything (POST because of the group list). */
	@PostMapping("/api/fees/preview")
	Preview preview(@RequestBody PreviewRequest body) {
		return fees.preview(body.referenceDate(), body.groupIds());
	}

}
