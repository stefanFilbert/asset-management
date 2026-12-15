package com.assethub.category;

import java.util.List;

/** A category with the values it ends up with after inheritance (FR-CAT-02): ancestors' fields come first. */
public record CategoryDetail(CategoryView category, Depreciation effectiveDepreciation, Integer effectiveUsefulLifeMonths,
		boolean effectiveBastRequired, List<CustomField> fields) {
}
