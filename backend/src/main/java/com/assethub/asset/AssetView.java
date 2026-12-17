package com.assethub.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import com.assethub.category.AssetGroup;
import com.assethub.category.DepreciationMethod;

/**
 * An asset as the reader may see it: {@code purchaseCost} and {@code bookValue} are null without the cost permission
 * (FR-AST-04), and
 * encrypted custom fields are left out of {@code customFields} and only named in {@code secretFields}.
 */
public record AssetView(
		long id,
		String tag,
		String name,
		AssetGroup group,
		long categoryId,
		String categoryName,
		String brand,
		String model,
		String serial,
		String hostname,
		AssetStatus status,
		AssetCondition condition,
		Long locationId,
		String locationName,
		Long departmentId,
		String departmentName,
		Long holderId,
		String holderName,
		BigDecimal purchaseCost,
		Currency purchaseCurrency,
		LocalDate purchaseDate,
		String vendor,
		String poNumber,
		LocalDate warrantyEnd,
		DepreciationMethod depreciationMethod,
		Integer usefulLifeMonths,
		BigDecimal bookValue, // latest calculated month; the cost when not depreciating; null when not calculated yet
		Map<String, Object> customFields,
		List<String> secretFields,
		long version,
		OffsetDateTime createdAt,
		OffsetDateTime updatedAt) {
}
