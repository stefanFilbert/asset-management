package com.assethub.stockopname.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.assethub.category.AssetGroup;

/** One opname with progress per location (FR-AUD-07). Counts are zero until it starts. */
public record OpnameView(long id, String name, LocalDate periodStart, LocalDate periodEnd, AssetGroup group,
		OpnameStatus status, OffsetDateTime createdAt, String createdBy, OffsetDateTime startedAt, OffsetDateTime closedAt,
		String closedBy, BigDecimal accuracy, List<LocationProgress> locations) {

	/**
	 * {@code verified}: expected assets seen (any result but missing); {@code found}: of those, confirmed as recorded;
	 * {@code mismatches}: open, unresolved ones.
	 */
	public record LocationProgress(long locationId, String locationName, List<Auditor> auditors, int expected, int verified,
			int found, int mismatches) {
	}

	public record Auditor(long id, String name) {
	}

}
