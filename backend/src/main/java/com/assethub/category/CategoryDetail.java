package com.assethub.category;

/** A category with the values it ends up with after inheritance (FR-CAT-02). */
public record CategoryDetail(CategoryView category, Depreciation effectiveDepreciation, Integer effectiveUsefulLifeMonths,
		boolean effectiveBastRequired) {
}
