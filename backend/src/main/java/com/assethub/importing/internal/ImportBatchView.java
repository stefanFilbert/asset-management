package com.assethub.importing.internal;

import java.time.OffsetDateTime;

/** One import or dry run. Assets were created only when the status is IMPORTED or PARTIAL: then {@code validRows} of them. */
public record ImportBatchView(long id, String fileName, long categoryId, String categoryName, ImportMode mode,
		boolean dryRun, ImportStatus status, int totalRows, int validRows, int errorCount, OffsetDateTime createdAt,
		String createdBy) {
}
