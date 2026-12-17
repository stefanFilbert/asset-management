package com.assethub.stockopname.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.assethub.category.AssetGroup;

/** A row in the opname list. {@code group} null means both groups. */
public record OpnameSummary(long id, String name, LocalDate periodStart, LocalDate periodEnd, AssetGroup group,
		OpnameStatus status, int locationCount, OffsetDateTime createdAt, OffsetDateTime closedAt, BigDecimal accuracy) {
}
