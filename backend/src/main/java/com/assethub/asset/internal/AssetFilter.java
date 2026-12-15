package com.assethub.asset.internal;

import java.util.List;

import com.assethub.asset.AssetStatus;
import com.assethub.category.AssetGroup;

/** Register filters (FR-AST-01/02); all optional. Category and location include everything below them. */
public record AssetFilter(String q, AssetGroup group, Long categoryId, List<AssetStatus> statuses, Long locationId,
		Long departmentId, Long holderId) {

	AssetFilter withoutGroup() {
		return new AssetFilter(q, null, categoryId, statuses, locationId, departmentId, holderId);
	}

}
