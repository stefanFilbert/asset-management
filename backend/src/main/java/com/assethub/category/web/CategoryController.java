package com.assethub.category.web;

import java.util.List;

import com.assethub.category.AssetGroup;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CategoryView;
import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import com.assethub.category.Depreciation;
import com.assethub.category.DepreciationMethod;
import com.assethub.category.internal.CategoryService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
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

/** Categories (FR-CAT-01…06, 09). Everyone signed in can read; group scope is checked in the service. */
@Tag(name = "categories")
@RestController
@RequestMapping("/api/v1/categories")
class CategoryController {

	private final CategoryService service;

	CategoryController(CategoryService service) {
		this.service = service;
	}

	@GetMapping
	List<CategoryView> listCategories(@RequestParam(defaultValue = "false") boolean includeInactive) {
		return service.list(includeInactive);
	}

	@GetMapping("/{id}")
	CategoryDetail getCategory(@PathVariable long id) {
		return service.detail(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('CATEGORY_MANAGE')")
	CategoryView createCategory(@RequestBody @Valid CreateCategory body) {
		return service.create(body.fields().toView(body.group()));
	}

	@PutMapping("/{id}")
	@PreAuthorize("@access.can('CATEGORY_MANAGE')")
	CategoryView updateCategory(@PathVariable long id, @RequestBody @Valid UpdateCategory body) {
		return service.update(id, body.fields().toView(null, body.active() == null || body.active()));
	}

	@PutMapping("/{id}/depreciation")
	@PreAuthorize("@access.can('CATEGORY_MANAGE') or @access.can('CATEGORY_DEPRECIATION_EDIT')")
	CategoryView updateCategoryDepreciation(@PathVariable long id, @RequestBody @Valid DepreciationRequest body) {
		return service.updateDepreciation(id, body.toDepreciation());
	}

	@PutMapping("/{id}/fields")
	@PreAuthorize("@access.can('CATEGORY_MANAGE')")
	CategoryDetail replaceCategoryFields(@PathVariable long id, @RequestBody @Valid List<@Valid FieldRequest> body) {
		var fields = new java.util.ArrayList<CustomField>();
		for (int i = 0; i < body.size(); i++) {
			var f = body.get(i);
			fields.add(new CustomField(id, f.key(), f.label().strip(), f.type(), Boolean.TRUE.equals(f.required()),
					f.options() == null ? null : f.options().stream().map(String::strip).toList(), i));
		}
		return service.replaceFields(id, fields);
	}

	/** Fields in display order; the list position becomes the sort order. */
	record FieldRequest(
			@NotBlank @Pattern(regexp = "^[a-z][a-z0-9_]{0,39}$") String key,
			@NotBlank @Size(max = 120) String label,
			@NotNull CustomFieldType type,
			Boolean required,
			@Size(max = 100) List<@NotNull @Size(max = 120) String> options) {
	}

	record CreateCategory(@NotNull AssetGroup group, @NotNull @Valid CategoryFields fields) {
	}

	record UpdateCategory(@NotNull @Valid CategoryFields fields, Boolean active) {
	}

	record CategoryFields(
			@NotBlank @Size(max = 20) String code,
			@NotBlank @Size(max = 120) String name,
			Long parentId,
			@NotBlank @Pattern(regexp = "^[A-Z0-9]+(-[A-Z0-9]+)*$") @Size(max = 16) String tagPrefix,
			@Size(max = 2000) String description,
			@NotNull @Valid DepreciationRequest depreciation,
			Boolean bastRequired) {

		CategoryView toView(AssetGroup group) {
			return toView(group, true);
		}

		CategoryView toView(AssetGroup group, boolean active) {
			return new CategoryView(0, code.strip(), name.strip(), group, parentId, tagPrefix, description,
					depreciation.toDepreciation(), bastRequired, active);
		}
	}

	record DepreciationRequest(DepreciationMethod method, @Min(1) @Max(4) Integer taxGroup,
			@Min(1) @Max(600) Integer usefulLifeMonths) {

		Depreciation toDepreciation() {
			return new Depreciation(method, taxGroup, usefulLifeMonths);
		}
	}

}
