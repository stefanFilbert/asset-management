package com.assethub.category;

import java.util.List;

/** A custom field definition. {@code categoryId} is the category that defines it, which may be an ancestor. */
public record CustomField(long categoryId, String key, String label, CustomFieldType type, boolean required,
		List<String> options, int sortOrder) {
}
