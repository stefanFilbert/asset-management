package com.assethub.importing.internal;

public enum ImportStatus {
	/** Dry run: checked only, nothing saved. */
	CHECKED,
	/** Every row imported. */
	IMPORTED,
	/** Valid rows imported, the others left out ({@link ImportMode#VALID_ROWS}). */
	PARTIAL,
	/** Nothing imported. */
	REJECTED
}
