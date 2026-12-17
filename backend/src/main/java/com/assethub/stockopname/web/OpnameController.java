package com.assethub.stockopname.web;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import com.assethub.category.AssetGroup;
import com.assethub.shared.web.PageResponse;
import com.assethub.stockopname.internal.MismatchService;
import com.assethub.stockopname.internal.MismatchView;
import com.assethub.stockopname.internal.OpnameService;
import com.assethub.stockopname.internal.OpnameStatus;
import com.assethub.stockopname.internal.OpnameSummary;
import com.assethub.stockopname.internal.OpnameView;
import com.assethub.stockopname.internal.Resolution;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Setting up and following stock opnames, and resolving what the auditors found (FR-AUD-01, 02, 07…09). */
@Tag(name = "opnames")
@RestController
@RequestMapping("/api/v1/opnames")
class OpnameController {

	private final OpnameService service;

	private final MismatchService mismatches;

	OpnameController(OpnameService service, MismatchService mismatches) {
		this.service = service;
		this.mismatches = mismatches;
	}

	/** {@code group} null: both groups. */
	record OpnameRequest(@NotBlank @Size(max = 160) String name, @NotNull LocalDate periodStart, @NotNull LocalDate periodEnd,
			AssetGroup group, @NotNull @Size(max = 200) List<@Valid LocationRequest> locations) {

		OpnameService.Input toInput() {
			return new OpnameService.Input(name, periodStart, periodEnd, group,
					locations.stream().map(l -> new OpnameService.LocationInput(l.locationId(), l.auditorIds())).toList());
		}
	}

	record LocationRequest(@NotNull Long locationId, @Size(max = 50) List<@NotNull Long> auditorIds) {
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	OpnameView createOpname(@RequestBody @Valid OpnameRequest body) {
		return service.create(body.toInput());
	}

	@GetMapping
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	PageResponse<OpnameSummary> listOpnames(@RequestParam(required = false) OpnameStatus status,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.search(status, q, page, size);
	}

	@GetMapping("/{id}")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	OpnameView getOpname(@PathVariable long id) {
		return service.detail(id);
	}

	/** Only while it is a draft. */
	@PutMapping("/{id}")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	OpnameView updateOpname(@PathVariable long id, @RequestBody @Valid OpnameRequest body) {
		return service.update(id, body.toInput());
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	void deleteOpname(@PathVariable long id) {
		service.delete(id);
	}

	@GetMapping("/{id}/mismatches")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	PageResponse<MismatchView> listMismatches(@PathVariable long id, @RequestParam(required = false) Long locationId,
			@RequestParam(defaultValue = "false") boolean openOnly, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return mismatches.search(id, locationId, openOnly, page, size);
	}

	/** {@code locationId}: where UPDATE_LOCATION moves the asset. */
	record ResolveRequest(@NotNull Resolution resolution, Long locationId, @Size(max = 1000) String note) {
	}

	@PostMapping("/{id}/scans/{scanId}/resolve")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	void resolveMismatch(@PathVariable long id, @PathVariable long scanId, @RequestBody @Valid ResolveRequest body) {
		mismatches.resolve(id, scanId, body.resolution(), body.locationId(), body.note());
	}

	@GetMapping("/{id}/scans/{scanId}/photo")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	ResponseEntity<byte[]> getScanPhoto(@PathVariable long id, @PathVariable long scanId) {
		var photo = mismatches.photo(id, scanId);
		return ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.type()))
			.cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate())
			.body(photo.bytes());
	}

	/** Fixes the accuracy and produces the PDF report (FR-AUD-09). */
	@PostMapping("/{id}/close")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	OpnameView closeOpname(@PathVariable long id) {
		return service.close(id);
	}

	@GetMapping(value = "/{id}/report", produces = MediaType.APPLICATION_PDF_VALUE)
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	ResponseEntity<byte[]> getOpnameReport(@PathVariable long id) {
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("opname-" + id + ".pdf").build().toString())
			.body(service.report(id));
	}

	/** Takes the expected-asset snapshot; auditors can scan from now on. */
	@PostMapping("/{id}/start")
	@PreAuthorize("@access.can('OPNAME_MANAGE')")
	OpnameView startOpname(@PathVariable long id) {
		return service.start(id);
	}

}
