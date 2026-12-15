package com.assethub.category;

/**
 * Default depreciation (FR-DPR-01). Useful life comes from the tax group (PMK 72/2023: 4, 8, 16 or 20 years)
 * or, when there is no tax group, from {@code usefulLifeMonths}.
 */
public record Depreciation(DepreciationMethod method, Integer taxGroup, Integer usefulLifeMonths) {

	private static final int[] TAX_GROUP_YEARS = { 4, 8, 16, 20 };

	/** Null when the method is NONE. */
	public Integer effectiveUsefulLifeMonths() {
		if (method == DepreciationMethod.NONE) {
			return null;
		}
		return taxGroup != null ? TAX_GROUP_YEARS[taxGroup - 1] * 12 : usefulLifeMonths;
	}

	/** Null when valid, otherwise why not. */
	public String problem() {
		if (method == null) {
			return taxGroup == null && usefulLifeMonths == null ? null : "Choose a method, or leave all depreciation fields empty to inherit.";
		}
		if (method == DepreciationMethod.NONE) {
			return taxGroup == null && usefulLifeMonths == null ? null : "No tax group or useful life when the method is NONE.";
		}
		return (taxGroup == null) == (usefulLifeMonths == null) ? "Give either a tax group or a custom useful life." : null;
	}

}
