package com.assethub.asset;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import com.assethub.category.DepreciationMethod;

/**
 * The editable fields of an asset, from the web form or another module (importing). Custom fields are validated by the
 * category module; text is expected stripped, with blanks as null.
 */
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
		Currency purchaseCurrency,
		LocalDate purchaseDate,
		String vendor,
		String poNumber,
		LocalDate warrantyEnd,
		DepreciationMethod depreciationMethod,
		Integer usefulLifeMonths,
		Map<String, Object> customFields) {

	public AssetInput withCost(BigDecimal cost, Currency currency) {
		return new AssetInput(categoryId, name, brand, model, serial, hostname, condition, locationId, departmentId, cost,
				currency, purchaseDate, vendor, poNumber, warrantyEnd, depreciationMethod, usefulLifeMonths, customFields);
	}

	public AssetInput withDepreciation(DepreciationMethod method, Integer months) {
		return new AssetInput(categoryId, name, brand, model, serial, hostname, condition, locationId, departmentId,
				purchaseCost, purchaseCurrency, purchaseDate, vendor, poNumber, warrantyEnd, method, months, customFields);
	}

}
