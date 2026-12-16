package com.assethub.handover;

import java.time.LocalDate;

import com.assethub.category.AssetGroup;

/**
 * What a BAST says, fixed when it is created so later edits to the asset or people do not change a signed document.
 * {@code giverName} hands the asset over, {@code receiverName} receives it.
 */
public record Bast(AssetGroup group, long assetId, String assetTag, String assetName, String brand, String model,
		String serial, String condition, String accessories, String notes, String giverName, String receiverName,
		String location, LocalDate dueBack) {
}
