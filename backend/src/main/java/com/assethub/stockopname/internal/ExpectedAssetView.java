package com.assethub.stockopname.internal;

/** An asset the auditor should find, as cached on the phone (FR-AUD-06). {@code lastResult} null: not scanned yet. */
public record ExpectedAssetView(String tag, String name, String serial, long locationId, String locationName,
		String holderName, ScanResult lastResult) {
}
