package com.assethub.importing.internal;

/** What happens when some rows have errors (FR-ADD-10). */
public enum ImportMode {
	/** Nothing is imported unless every row is valid. */
	ALL_OR_NOTHING,
	/** The valid rows are imported; the others are reported. */
	VALID_ROWS
}
