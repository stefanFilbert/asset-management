package com.assethub.assignment.internal;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import com.assethub.asset.AssetCondition;
import com.assethub.category.AssetGroup;

/** One check-out, and its check-in once the asset is back. {@code outStatus}: WAITING, SIGNED or VOID. */
public record AssignmentView(long id, String assetTag, String assetName, AssetGroup group, Long employeeId,
		String employeeName, Long locationId, String locationName, AssignmentType type, LocalDate dueBack,
		AssetCondition conditionOut, String accessoriesOut, String notesOut, OffsetDateTime checkedOutAt,
		String checkedOutBy, long outDocumentId, String outNumber, String outStatus, AssetCondition conditionIn,
		String accessoriesIn, String notesIn, OffsetDateTime checkedInAt, String checkedInBy, Long inDocumentId,
		String inNumber) {
}
