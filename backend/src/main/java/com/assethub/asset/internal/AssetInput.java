package com.assethub.asset.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import com.assethub.asset.AssetCondition;
import com.assethub.category.DepreciationMethod;

/** The editable fields of an asset, as sent by the client. Custom fields are validated by the category module. */
public record AssetInput(
		long categoryId,
		String name,
		String brand,
		String model,
		String serial,
		String hostname,
		AssetCondition condition,
		Long locationId,
		Long departmentId,
		BigDecimal purchaseCost,
		LocalDate purchaseDate,
		String vendor,
		String poNumber,
		LocalDate warrantyEnd,
		DepreciationMethod depreciationMethod,
		Integer usefulLifeMonths,
		Map<String, Object> customFields) {

	AssetInput withCost(BigDecimal cost) {
		return new AssetInput(categoryId, name, brand, model, serial, hostname, condition, locationId, departmentId, cost,
				purchaseDate, vendor, poNumber, warrantyEnd, depreciationMethod, usefulLifeMonths, customFields);
	}

	AssetInput withDepreciation(DepreciationMethod method, Integer months) {
		return new AssetInput(categoryId, name, brand, model, serial, hostname, condition, locationId, departmentId,
				purchaseCost, purchaseDate, vendor, poNumber, warrantyEnd, method, months, customFields);
	}

}
