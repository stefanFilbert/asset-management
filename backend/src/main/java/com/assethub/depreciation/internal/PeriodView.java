package com.assethub.depreciation.internal;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** A calculated month ({@code yyyy-MM}) with totals per currency over the assets the reader may see. */
public record PeriodView(String period, OffsetDateTime calculatedAt, String calculatedBy, OffsetDateTime closedAt,
		String closedBy, int assets, List<Total> totals) {

	public record Total(String currency, BigDecimal cost, BigDecimal amount, BigDecimal accumulated, BigDecimal bookValue) {
	}

}
