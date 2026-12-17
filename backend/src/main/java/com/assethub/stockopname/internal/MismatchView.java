package com.assethub.stockopname.internal;

import java.time.OffsetDateTime;

/**
 * The latest scan of an asset (or unregistered tag) when it is not a plain FOUND. {@code expectedLocationName} is where
 * the snapshot put the asset, null when it was not expected anywhere in this opname.
 */
public record MismatchView(long scanId, long locationId, String locationName, String tag, String assetName,
		ScanResult result, String note, boolean hasPhoto, OffsetDateTime scannedAt, String scannedBy,
		String expectedLocationName, String holderName, Resolution resolution, String resolutionNote,
		OffsetDateTime resolvedAt, String resolvedBy) {
}
