package com.assethub.category;

/** A category as stored. Null depreciation fields and bastRequired mean "inherit from the parent". */
public record CategoryView(long id, String code, String name, AssetGroup group, Long parentId, String tagPrefix,
		String description, Depreciation depreciation, Boolean bastRequired, boolean active) {
}
