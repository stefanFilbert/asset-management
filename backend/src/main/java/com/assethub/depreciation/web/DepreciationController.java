package com.assethub.depreciation.web;

import java.time.LocalDate;

import com.assethub.category.AssetGroup;
import com.assethub.depreciation.internal.AssetDepreciationView;
import com.assethub.depreciation.internal.DepreciationOverview;
import com.assethub.depreciation.internal.DepreciationService;
import com.assethub.depreciation.internal.EntryView;
import com.assethub.depreciation.internal.PeriodView;
import com.assethub.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Monthly depreciation and book values (FR-DPR-01…03). Months are written {@code yyyy-MM}. */
@Tag(name = "depreciation")
@RestController
@RequestMapping("/api/v1/depreciation")
class DepreciationController {

	private final DepreciationService service;

	DepreciationController(DepreciationService service) {
		this.service = service;
	}

	/** Calculated months, newest first, with totals over the assets in the reader's scope. */
	@GetMapping("/periods")
	@PreAuthorize("@access.can('DEPRECIATION_VIEW')")
	DepreciationOverview listDepreciationPeriods() {
		return service.overview();
	}

	/** Calculates a month, or calculates an open month again. Needs the ALL scope. */
	@PostMapping("/periods/{period}/calculate")
	@PreAuthorize("@access.can('DEPRECIATION_MANAGE')")
	PeriodView calculateDepreciation(@PathVariable String period) {
		return service.calculate(period);
	}

	/** Closes a month for good. Needs the ALL scope. */
	@PostMapping("/periods/{period}/close")
	@PreAuthorize("@access.can('DEPRECIATION_MANAGE')")
	PeriodView closeDepreciationPeriod(@PathVariable String period) {
		return service.close(period);
	}

	/** The month's entries by asset tag. */
	@GetMapping("/periods/{period}/entries")
	@PreAuthorize("@access.can('DEPRECIATION_VIEW')")
	PageResponse<EntryView> listDepreciationEntries(@PathVariable String period, @RequestParam(required = false) AssetGroup group,
			@RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.entries(period, group, q, page, size);
	}

	/** An asset's stored months and its book value on {@code at} (default today), for readers who may see its cost. */
	@GetMapping("/assets/{tag}")
	@PreAuthorize("@access.can('ASSET_COST_VIEW')")
	AssetDepreciationView getAssetDepreciation(@PathVariable String tag,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate at) {
		return service.asset(tag, at);
	}

}
