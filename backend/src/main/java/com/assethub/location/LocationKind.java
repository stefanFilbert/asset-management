package com.assethub.location;

public enum LocationKind {
	SITE,
	FLOOR,
	ROOM;

	/** The kind a parent must have; null for a site. */
	public LocationKind parentKind() {
		return switch (this) {
			case SITE -> null;
			case FLOOR -> SITE;
			case ROOM -> FLOOR;
		};
	}
}
