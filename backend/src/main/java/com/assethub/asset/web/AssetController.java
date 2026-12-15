package com.assethub.asset.web;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetView;
import com.assethub.asset.internal.AssetInput;
import com.assethub.asset.internal.AssetService;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.web.Problems;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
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
					locationId, departmentId, purchaseCost, purchaseDate, text(vendor), text(poNumber), warrantyEnd,
					depreciationMethod, usefulLifeMonths, customFields == null ? Map.of() : customFields);
		}

		private static String text(String s) {
			return s == null || s.isBlank() ? null : s.strip();
		}
	}

}
