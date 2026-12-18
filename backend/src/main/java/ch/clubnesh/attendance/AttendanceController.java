package ch.clubnesh.attendance;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.attendance.AttendanceReports.GroupReport;
import ch.clubnesh.attendance.AttendanceReports.MemberReport;
import ch.clubnesh.attendance.AttendanceService.AttendanceList;
import ch.clubnesh.attendance.AttendanceService.Change;
import ch.clubnesh.attendance.AttendanceService.Guest;
import ch.clubnesh.attendance.AttendanceService.HistoryEntry;
import ch.clubnesh.attendance.AttendanceService.Result;
import ch.clubnesh.attendance.AttendanceService.TrainerRef;

/** Attendance and its reports; the group check for trainers happens in the services. */
@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'TRAINER')")
class AttendanceController {

	private final AttendanceService attendance;
	private final AttendanceReports reports;

	AttendanceController(AttendanceService attendance, AttendanceReports reports) {
		this.attendance = attendance;
		this.reports = reports;
	}

	@GetMapping("/api/trainings/{id}/attendance")
	AttendanceList list(@PathVariable UUID id) {
		return attendance.list(id);
	}

	/** Idempotent; the newest {@code recordedAt} wins. */
	@PutMapping("/api/trainings/{id}/attendance/{memberId}")
	Result set(@PathVariable UUID id, @PathVariable UUID memberId, @RequestBody Change change) {
		return attendance.set(id, memberId, change);
	}

	/** "Alle anwesend" (or another status) for all participants. */
	@PutMapping("/api/trainings/{id}/attendance")
	AttendanceList setAll(@PathVariable UUID id, @RequestBody Change change) {
		return attendance.setAll(id, change);
	}

	@GetMapping("/api/trainings/{id}/attendance/{memberId}/history")
	List<HistoryEntry> history(@PathVariable UUID id, @PathVariable UUID memberId) {
		return attendance.history(id, memberId);
	}

	record Trainers(List<UUID> userIds) {
	}

	@PutMapping("/api/trainings/{id}/trainers")
	List<TrainerRef> trainers(@PathVariable UUID id, @RequestBody Trainers body) {
		return attendance.setTrainers(id, body.userIds());
	}

	record GuestInput(String name, String phone) {
	}

	@PostMapping("/api/trainings/{id}/guests")
	ResponseEntity<Guest> addGuest(@PathVariable UUID id, @RequestBody GuestInput body) {
		return ResponseEntity.status(HttpStatus.CREATED).body(attendance.addGuest(id, body.name(), body.phone()));
	}

	@DeleteMapping("/api/trainings/{id}/guests/{guestId}")
	ResponseEntity<Void> removeGuest(@PathVariable UUID id, @PathVariable UUID guestId) {
		attendance.removeGuest(id, guestId);
		return ResponseEntity.noContent().build();
	}

	@GetMapping("/api/groups/{groupId}/attendance-report")
	GroupReport groupReport(@PathVariable UUID groupId, @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		return reports.group(groupId, from, to);
	}

	@GetMapping("/api/groups/{groupId}/attendance-export")
	ResponseEntity<byte[]> export(@PathVariable UUID groupId,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		var body = new ByteArrayOutputStream();
		reports.exportCsv(groupId, from, to, body);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"anwesenheit-" + from + "-" + to + ".csv\"")
			.contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
			.body(body.toByteArray());
	}

	@GetMapping("/api/members/{memberId}/attendance")
	@PreAuthorize("hasRole('ADMIN')")
	MemberReport memberReport(@PathVariable UUID memberId,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		return reports.member(memberId, from, to);
	}

}
