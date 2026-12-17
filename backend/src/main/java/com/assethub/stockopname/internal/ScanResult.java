package com.assethub.stockopname.internal;

/** What the auditor reported (FR-AUD-03). Everything but FOUND is a mismatch. */
public enum ScanResult {
	FOUND,
	MISSING,
	WRONG_LOCATION,
	DAMAGED,
	NOT_REGISTERED,
	SERIAL_DIFFERS
}
