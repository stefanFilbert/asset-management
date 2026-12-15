package com.assethub.asset;

import java.util.Set;

/** Asset life cycle (FR-AST-09). The server rejects every transition not listed here. */
public enum AssetStatus {

	DRAFT, AVAILABLE, IN_USE, MAINTENANCE, RETIRED, DISPOSED;

	public Set<AssetStatus> next() {
		return switch (this) {
			case DRAFT -> Set.of(AVAILABLE);
			case AVAILABLE -> Set.of(IN_USE, MAINTENANCE, RETIRED);
			case IN_USE -> Set.of(AVAILABLE, MAINTENANCE);
			case MAINTENANCE -> Set.of(AVAILABLE, IN_USE, RETIRED);
			case RETIRED -> Set.of(AVAILABLE, DISPOSED);
			case DISPOSED -> Set.of();
		};
	}

	public boolean canMoveTo(AssetStatus target) {
		return next().contains(target);
	}

}
