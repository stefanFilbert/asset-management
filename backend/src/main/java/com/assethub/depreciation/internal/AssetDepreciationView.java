package com.assethub.depreciation.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.assethub.category.DepreciationMethod;

/**
 * An asset's stored depreciation, newest month first, and its book value on {@code at} (FR-DPR-03). {@code bookValue}
 * is null when it cannot be derived from stored months: bought after {@code at}, or depreciating but not calculated
 * up to {@code at} yet.
 */
public record AssetDepreciationView(String tag, DepreciationMethod method, Integer usefulLifeMonths, String currency,
		BigDecimal cost, LocalDate at, BigDecimal bookValue, List<Entry> entries) {

	public record Entry(String period, BigDecimal amount, BigDecimal accumulated, BigDecimal bookValue, boolean closed) {
	}

}
