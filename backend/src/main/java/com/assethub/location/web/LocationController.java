package com.assethub.location.web;

import java.util.List;

import com.assethub.location.LocationKind;
import com.assethub.location.LocationView;
import com.assethub.location.internal.LocationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Site › floor › room (FR-LOC-01/02). Everyone signed in can read; changes need LOCATION_MANAGE. */
@Tag(name = "locations")
@RestController
@RequestMapping("/api/v1/locations")
class LocationController {

	private final LocationService service;

	LocationController(LocationService service) {
		this.service = service;
	}

	/** Flat list; the client builds the tree from parentId. */
	@GetMapping
	List<LocationView> listLocations(@RequestParam(defaultValue = "false") boolean includeInactive) {
		return service.list(includeInactive);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('LOCATION_MANAGE')")
	LocationView createLocation(@RequestBody @Valid CreateLocation body) {
		return service.create(body.parentId(), body.kind(), body.name());
	}

	@PutMapping("/{id}")
	@PreAuthorize("@access.can('LOCATION_MANAGE')")
	LocationView updateLocation(@PathVariable long id, @RequestBody @Valid UpdateLocation body) {
		return service.update(id, body.name(), body.active());
	}

	record CreateLocation(Long parentId, @NotNull LocationKind kind, @NotBlank @Size(max = 120) String name) {
	}

	record UpdateLocation(@NotBlank @Size(max = 120) String name, boolean active) {
	}

}
