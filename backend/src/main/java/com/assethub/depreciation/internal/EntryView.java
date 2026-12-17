package com.assethub.depreciation.internal;

import java.math.BigDecimal;

import com.assethub.category.AssetGroup;

/** One asset's depreciation in a month. Amounts are in {@code currency}, the asset's purchase currency. */
public record EntryView(String tag, String name, AssetGroup group, String categoryName, String currency, BigDecimal cost,
		BigDecimal amount, BigDecimal accumulated, BigDecimal bookValue) {
}
