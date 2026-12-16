package com.assethub.selfservice.internal;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * An asset checked out to the signed-in employee and not yet returned (FR-ESS-01). {@code type}: PERMANENT or LOAN.
 * {@code bastStatus}: WAITING for their signature, SIGNED by them, or RECORDED by staff when the category needs no
 * signature. {@code bastId} is the document to sign while it waits.
 */
public record MyAssetView(String assetTag, String assetName, String categoryName, String brand, String model,
		String serial, String type, OffsetDateTime since, LocalDate dueBack, String condition, String accessories,
		long bastId, String bastNumber, String bastStatus) {
}
