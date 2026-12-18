package ch.clubnesh.training;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.training.TrainingService.Closure;
import ch.clubnesh.training.TrainingService.Series;
import ch.clubnesh.training.TrainingService.SeriesInput;
import ch.clubnesh.training.TrainingService.Training;
import ch.clubnesh.training.TrainingService.TrainingInput;

/** Training plan; group-specific access is checked in {@link TrainingService}. */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
class TrainingController {

	private final TrainingService trainings;

	TrainingController(TrainingService trainings) {
		this.trainings = trainings;
	}

	@GetMapping("/api/groups/{groupId}/series")
	List<Series> series(@PathVariable UUID groupId) {
		return trainings.series(groupId);
	}

	@PostMapping("/api/groups/{groupId}/series")
	ResponseEntity<Series> createSeries(@PathVariable UUID groupId, @RequestBody SeriesInput in) {
		return ResponseEntity.status(HttpStatus.CREATED).body(trainings.createSeries(groupId, in));
	}

	/** Changes the series from {@code from} on (default today); earlier trainings stay. */
	@PutMapping("/api/series/{id}")
	Series changeSeries(@PathVariable UUID id, @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestBody SeriesInput in) {
		return trainings.changeSeries(id, from, in);
	}

	@DeleteMapping("/api/series/{id}")
	ResponseEntity<Void> deleteSeries(@PathVariable UUID id) {
		trainings.deleteSeries(id);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/api/groups/{groupId}/trainings")
	List<Training> trainings(@PathVariable UUID groupId, @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		return trainings.trainings(groupId, from, to);
	}

	@PostMapping("/api/groups/{groupId}/trainings")
	ResponseEntity<Training> createTraining(@PathVariable UUID groupId, @RequestBody TrainingInput in) {
		return ResponseEntity.status(HttpStatus.CREATED).body(trainings.createTraining(groupId, in));
	}

	@GetMapping("/api/trainings/upcoming")
	List<Training> upcoming(@RequestParam(defaultValue = "14") int days) {
		return trainings.upcoming(days);
	}

	@GetMapping("/api/trainings/{id}")
	Training training(@PathVariable UUID id) {
		return trainings.training(id);
	}

	@PutMapping("/api/trainings/{id}")
	Training update(@PathVariable UUID id, @RequestBody TrainingInput in) {
		return trainings.updateTraining(id, in);
	}

	record Cancel(String reason) {
	}

	@PostMapping("/api/trainings/{id}/cancel")
	Training cancel(@PathVariable UUID id, @RequestBody Cancel body) {
		return trainings.cancel(id, body.reason());
	}

	@PostMapping("/api/trainings/{id}/uncancel")
	Training uncancel(@PathVariable UUID id) {
		return trainings.uncancel(id);
	}

	@GetMapping("/api/closures")
	@PreAuthorize("hasAnyRole('ADMIN', 'TREASURER', 'TRAINER')")
	List<Closure> closures() {
		return trainings.closures();
	}

	@PostMapping("/api/closures")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Closure> createClosure(@RequestBody Closure body) {
		return ResponseEntity.status(HttpStatus.CREATED)
			.body(trainings.createClosure(body.label(), body.fromDate(), body.toDate()));
	}

	@DeleteMapping("/api/closures/{id}")
	@PreAuthorize("hasRole('ADMIN')")
	ResponseEntity<Void> deleteClosure(@PathVariable UUID id) {
		trainings.deleteClosure(id);
		return ResponseEntity.noContent().build();
	}

}
