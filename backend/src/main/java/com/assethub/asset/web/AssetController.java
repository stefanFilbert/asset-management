package com.assethub.asset.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetCounts;
import com.assethub.asset.AssetHistoryEntry;
import com.assethub.asset.AssetInput;
import com.assethub.asset.AssetStatus;
import com.assethub.asset.AssetView;
import com.assethub.asset.Currency;
import com.assethub.asset.internal.AssetFilter;
import com.assethub.asset.internal.AssetService;
import com.assethub.category.AssetGroup;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Assets (FR-AST, FR-ADD). Reads and writes are limited to the user's scope; cost is removed without permission. */
@Tag(name = "assets")
@RestController
@RequestMapping("/api/v1/assets")
class AssetController {

	private final AssetService service;

	AssetController(AssetService service) {
		this.service = service;
	}

	/** Register list (FR-AST-01/02). {@code sort}: tag, name, status, purchaseDate, warrantyEnd or updatedAt, then asc/desc. */
	@GetMapping
	@PreAuthorize("@access.can('ASSET_VIEW')")
	PageResponse<AssetView> listAssets(@ParameterObject AssetQuery query, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, @RequestParam(defaultValue = "tag,asc") String sort) {
		return service.list(query.toFilter(), sort, page, size);
	}

	/** Tab counts (FR-AST-03); the group filter is ignored. */
	@GetMapping("/counts")
	@PreAuthorize("@access.can('ASSET_VIEW')")
	AssetCounts countAssets(@ParameterObject AssetQuery query) {
		return service.counts(query.toFilter());
	}

	/** The filtered list as CSV for Excel (FR-AST-08), at most 50,000 rows. */
	@GetMapping(value = "/export", produces = "text/csv")
	@PreAuthorize("@access.can('ASSET_VIEW')")
	void exportAssets(@ParameterObject AssetQuery query, @RequestParam(defaultValue = "tag,asc") String sort,
			HttpServletResponse response) throws IOException {
		response.setContentType("text/csv; charset=UTF-8");
		response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"assets.csv\"");
		service.exportCsv(query.toFilter(), sort, response.getWriter());
	}

	/** Filters shared by the list, counts and export. */
	record AssetQuery(String q, AssetGroup group, Long categoryId, List<AssetStatus> status, Long locationId, Long departmentId,
			Long holderId) {

		AssetFilter toFilter() {
			return new AssetFilter(q, group, categoryId, status, locationId, departmentId, holderId);
		}
	}

	/** The ETag is the version; send it back in If-Match when updating. */
	@GetMapping("/{tag}")
	@PreAuthorize("@access.can('ASSET_VIEW')")
	ResponseEntity<AssetView> getAsset(@PathVariable String tag) {
		var asset = service.get(tag);
		return ResponseEntity.ok().eTag(String.valueOf(asset.version())).body(asset);
	}

	/** Tag generated from the category prefix (FR-ADD-02). {@code draft: true} saves a draft (FR-ADD-08). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('ASSET_EDIT')")
	AssetView createAsset(@RequestBody @Valid AssetRequest body) {
		return service.create(body.toInput(), Boolean.TRUE.equals(body.draft()));
	}

	/** 409 VERSION_CONFLICT when If-Match is not the current version (SRS §7.2). {@code draft} is ignored. */
	@PutMapping("/{tag}")
	@PreAuthorize("@access.can('ASSET_EDIT')")
	AssetView updateAsset(@PathVariable String tag, @RequestHeader("If-Match") String ifMatch, @RequestBody @Valid AssetRequest body) {
		return service.update(tag, version(ifMatch), body.toInput());
	}

	/** Timeline of changes, newest first (FR-AST-06). */
	@GetMapping("/{tag}/history")
	@PreAuthorize("@access.can('ASSET_VIEW')")
	PageResponse<AssetHistoryEntry> getAssetHistory(@PathVariable String tag, @RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.history(tag, page, size);
	}

	/** Valid moves only (FR-AST-09); 409 INVALID_TRANSITION otherwise. Check-out and check-in set "in use". */
	@PostMapping("/{tag}/status")
	@PreAuthorize("@access.can('ASSET_EDIT')")
	AssetView changeAssetStatus(@PathVariable String tag, @RequestBody @Valid StatusRequest body) {
		return service.changeStatus(tag, body.status(), body.reason());
	}

	record StatusRequest(@NotNull AssetStatus status, @Size(max = 500) String reason) {
	}

	private static long version(String ifMatch) {
		try {
			return Long.parseLong(ifMatch.replace("W/", "").replace("\"", "").strip());
		}
		catch (NumberFormatException e) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_IF_MATCH", "If-Match must be the asset version, for example \"3\".");
		}
	}

	record AssetRequest(
			@NotNull Long categoryId,
			@NotBlank @Size(max = 160) String name,
			@Size(max = 80) String brand,
			@Size(max = 120) String model,
			@Size(max = 80) String serial,
			@Size(max = 63) String hostname,
			@NotNull AssetCondition condition,
			Long locationId,
			Long departmentId,
			@PositiveOrZero @Digits(integer = 16, fraction = 2) BigDecimal purchaseCost,
			Currency purchaseCurrency,
			LocalDate purchaseDate,
			@Size(max = 160) String vendor,
			@Size(max = 64) String poNumber,
			LocalDate warrantyEnd,
			DepreciationMethod depreciationMethod,
			@Positive @Max(600) Integer usefulLifeMonths,
			Map<String, Object> customFields,
			Boolean draft) {

		AssetInput toInput() {
			return new AssetInput(categoryId, name.strip(), text(brand), text(model), text(serial), text(hostname), condition,
					locationId, departmentId, purchaseCost, purchaseCurrency == null ? Currency.IDR : purchaseCurrency, purchaseDate, text(vendor), text(poNumber), warrantyEnd,
					depreciationMethod, usefulLifeMonths, customFields == null ? Map.of() : customFields);
		}

		private static String text(String s) {
			return s == null || s.isBlank() ? null : s.strip();
		}
	}

}
