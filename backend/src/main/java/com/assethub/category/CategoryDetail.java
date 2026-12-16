package com.assethub.category;

import java.util.List;

/**
 * A category with the values it ends up with after inheritance (FR-CAT-02): ancestors' fields come first.
 * {@code effectiveBastRequired}: the receiver signs the check-out BAST; true when no category in the chain says otherwise.
 */
public record CategoryDetail(CategoryView category, Depreciation effectiveDepreciation, Integer effectiveUsefulLifeMonths,
		boolean effectiveBastRequired, List<CustomField> fields) {
}
