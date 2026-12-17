package com.assethub.assignment.web;

import java.time.LocalDate;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetStatus;
import com.assethub.assignment.internal.AssignmentService;
import com.assethub.assignment.internal.AssignmentTab;
import com.assethub.assignment.internal.AssignmentType;
import com.assethub.assignment.internal.AssignmentView;
import com.assethub.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Check-out, check-in and the Assignments page (FR-CHK-01, 02, 06, 07). Scoped by the check-out permission's groups. */
@Tag(name = "assignments")
@RestController
@RequestMapping("/api/v1/assignments")
class AssignmentController {

	private final AssignmentService service;

	AssignmentController(AssignmentService service) {
		this.service = service;
	}

	/** {@code employeeId} and/or {@code locationId}; a loan needs {@code dueBack}. */
	record CheckOutRequest(@NotBlank String assetTag, Long employeeId, Long locationId, @NotNull AssignmentType type,
			LocalDate dueBack, @NotNull AssetCondition condition, @Size(max = 500) String accessories,
			@Size(max = 1000) String notes) {
	}

	/** {@code target}: AVAILABLE or MAINTENANCE. A null location keeps the asset where it is. */
	record CheckInRequest(@NotNull AssetStatus target, Long locationId, @NotNull AssetCondition condition,
			@Size(max = 500) String accessories, @Size(max = 1000) String notes) {
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	AssignmentView checkOut(@RequestBody @Valid CheckOutRequest body) {
		return service.checkOut(new AssignmentService.CheckOut(body.assetTag().strip(), body.employeeId(), body.locationId(),
				body.type(), body.dueBack(), body.condition(), body.accessories(), body.notes()));
	}

	@PostMapping("/{id}/check-in")
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	AssignmentView checkIn(@PathVariable long id, @RequestBody @Valid CheckInRequest body) {
		return service.checkIn(id, new AssignmentService.CheckIn(body.target(), body.locationId(), body.condition(),
				body.accessories(), body.notes()));
	}

	@GetMapping
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	PageResponse<AssignmentView> listAssignments(@RequestParam(defaultValue = "ACTIVE") AssignmentTab tab,
			@RequestParam(required = false) String q, @RequestParam(required = false) String assetTag,
			@RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.search(tab, q, assetTag, page, size);
	}

	/** A new signing link for a BAST still waiting; the old link stops working. */
	@PostMapping("/{id}/resend-link")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	void resendLink(@PathVariable long id) {
		service.resendLink(id);
	}

	/** Emails the holder of an overdue loan. */
	@PostMapping("/{id}/reminder")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	void sendReminder(@PathVariable long id) {
		service.remind(id);
	}

}
