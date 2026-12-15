package com.assethub.category;

import java.util.Map;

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

	/**
	 * Validates custom-field values for a category, including inherited fields, and returns them normalised.
	 * Throws 400 {@code INVALID_CUSTOM_FIELDS} with {@code errors: {key: code}} when any value is wrong.
	 */
	public Map<String, Object> validateCustomFields(long categoryId, Map<String, ?> values) {
		var result = service.validateCustomFields(categoryId, values);
		if (!result.errors().isEmpty()) {
			var e = Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CUSTOM_FIELDS", "Some custom fields are invalid.");
			e.getBody().setProperty("errors", result.errors());
			throw e;
		}
		return result.values();
	}

}
