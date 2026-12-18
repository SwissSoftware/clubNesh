package ch.clubnesh.club;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ch.clubnesh.club.PlatformClubService.ClubSummary;

/** Platform operator only ({@code /api/platform/**}, see SecurityConfig). */
@RestController
@RequestMapping("/api/platform/clubs")
class PlatformClubController {

	private final PlatformClubService clubs;

	PlatformClubController(PlatformClubService clubs) {
		this.clubs = clubs;
	}

	record NewClub(String name, String code, String adminEmail) {
	}

	@GetMapping
	List<ClubSummary> list() {
		return clubs.list();
	}

	@PostMapping
	ResponseEntity<ClubSummary> create(@RequestBody NewClub club) {
		return ResponseEntity.status(HttpStatus.CREATED).body(clubs.create(club.name(), club.code(), club.adminEmail()));
	}

	@DeleteMapping("/{id}")
	ResponseEntity<Void> delete(@PathVariable UUID id, @RequestParam(required = false) String confirm) {
		clubs.delete(id, confirm);
		return ResponseEntity.noContent().build();
	}

}
