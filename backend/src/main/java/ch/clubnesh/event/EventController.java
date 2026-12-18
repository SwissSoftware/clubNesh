package ch.clubnesh.event;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.event.EventService.EventDetail;
import ch.clubnesh.event.EventService.EventInput;
import ch.clubnesh.event.EventService.EventSummary;
import ch.clubnesh.event.EventService.Shift;
import ch.clubnesh.event.EventService.ShiftInput;
import ch.clubnesh.event.EventSignups.AdminSignup;

/** Events for the club admin only (spec event-staffing). */
@RestController
@RequestMapping("/api/events")
@PreAuthorize("hasRole('ADMIN')")
class EventController {

	private final EventService events;
	private final EventSignups signups;

	EventController(EventService events, EventSignups signups) {
		this.events = events;
		this.signups = signups;
	}

	@GetMapping
	List<EventSummary> list() {
		return events.list();
	}

	@PostMapping
	ResponseEntity<EventDetail> create(@RequestBody EventInput input) {
		return ResponseEntity.status(HttpStatus.CREATED).body(events.create(input));
	}

	@GetMapping("/{id}")
	EventDetail get(@PathVariable UUID id) {
		return events.get(id);
	}

	@PutMapping("/{id}")
	EventDetail update(@PathVariable UUID id, @RequestBody EventInput input) {
		return events.update(id, input);
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@PathVariable UUID id) {
		events.delete(id);
		return ResponseEntity.noContent().build();
	}

	record StatusChange(String status) {
	}

	@PostMapping("/{id}/status")
	EventDetail setStatus(@PathVariable UUID id, @RequestBody StatusChange body) {
		return events.setStatus(id, body.status());
	}

	@PostMapping("/{id}/token")
	EventDetail renewToken(@PathVariable UUID id) {
		return events.renewToken(id);
	}

	@PostMapping("/{id}/shifts")
	ResponseEntity<Shift> createShift(@PathVariable UUID id, @RequestBody ShiftInput input) {
		return ResponseEntity.status(HttpStatus.CREATED).body(events.createShift(id, input));
	}

	@PutMapping("/{id}/shifts/{shiftId}")
	Shift updateShift(@PathVariable UUID id, @PathVariable UUID shiftId, @RequestBody ShiftInput input) {
		return events.updateShift(id, shiftId, input);
	}

	@DeleteMapping("/{id}/shifts/{shiftId}")
	ResponseEntity<Void> deleteShift(@PathVariable UUID id, @PathVariable UUID shiftId,
			@RequestParam(defaultValue = "true") boolean notify) {
		events.deleteShift(id, shiftId, notify);
		return ResponseEntity.noContent().build();
	}

	record ShiftOrder(List<UUID> shiftIds) {
	}

	@PutMapping("/{id}/shift-order")
	EventDetail reorder(@PathVariable UUID id, @RequestBody ShiftOrder body) {
		return events.reorderShifts(id, body.shiftIds());
	}

	@PostMapping("/{id}/shifts/{shiftId}/signups")
	ResponseEntity<EventDetail> addSignup(@PathVariable UUID id, @PathVariable UUID shiftId,
			@RequestBody AdminSignup body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(signups.addByAdmin(id, shiftId, body));
	}

	@DeleteMapping("/{id}/signups/{signupId}")
	EventDetail removeSignup(@PathVariable UUID id, @PathVariable UUID signupId,
			@RequestParam(defaultValue = "true") boolean notify) {
		return signups.removeByAdmin(id, signupId, notify);
	}

	@GetMapping("/{id}/signups.csv")
	ResponseEntity<byte[]> csv(@PathVariable UUID id) {
		var out = new ByteArrayOutputStream();
		events.writeCsv(id, out);
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment().filename(events.fileName(id), StandardCharsets.UTF_8).build().toString())
			.body(out.toByteArray());
	}

}
