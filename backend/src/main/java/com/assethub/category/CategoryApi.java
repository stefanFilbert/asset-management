package com.assethub.category;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.assethub.category.internal.CategoryService;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Entry point for other modules (asset, importing). */
@Component
public class CategoryApi {

	private final CategoryService service;

	CategoryApi(CategoryService service) {
		this.service = service;
	}

	public CategoryDetail detail(long categoryId) {
		return service.detail(categoryId);
	}

	/** The category and all its sub-categories, so filtering on a category includes them. */
	public Set<Long> withDescendants(long categoryId) {
		return service.withDescendants(categoryId);
	}

	/**
	 * Reserves the next asset tag of the category (FR-ADD-02) in the tag format from the general settings, for
	 * example {@code AST-LPT-00042}. Locks the category row until the caller's transaction ends, so two saves never
	 * get the same number.
	 */
	public String nextTag(long categoryId) {
		return service.nextTag(categoryId);
	}

	/** Like {@link #nextTag}, for {@code count} assets at once: one consecutive run of numbers (imports). */
	public List<String> nextTags(long categoryId, int count) {
		return service.nextTags(categoryId, count);
	}

	/**
	 * Validates custom-field values for a category, including inherited fields, and returns them normalised.
	 * Throws 400 {@code INVALID_CUSTOM_FIELDS} with {@code errors: {key: code}} when any value is wrong.
	 */
	public Map<String, Object> validateCustomFields(long categoryId, Map<String, ?> values) {
		return validateCustomFields(categoryId, values, false);
	}

	/** As above; with {@code allowMissingRequired} a draft may leave required fields empty (FR-ADD-08). */
	public Map<String, Object> validateCustomFields(long categoryId, Map<String, ?> values, boolean allowMissingRequired) {
		return validateCustomFields(service.detail(categoryId), values, allowMissingRequired);
	}

	/** As above, against a category already read with {@link #detail}, which saves reading it again. */
	public Map<String, Object> validateCustomFields(CategoryDetail category, Map<String, ?> values, boolean allowMissingRequired) {
		var result = service.validateCustomFields(category.fields(), values);
		var errors = new TreeMap<>(result.errors());
		if (allowMissingRequired) {
			errors.values().removeIf("REQUIRED"::equals);
		}
		if (!errors.isEmpty()) {
			var e = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CUSTOM_FIELDS", "Some custom fields are invalid.");
			e.getBody().setProperty("errors", errors);
			throw e;
		}
		return result.values();
	}

}
