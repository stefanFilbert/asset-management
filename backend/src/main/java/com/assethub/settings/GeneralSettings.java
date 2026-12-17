package com.assethub.settings;

import java.time.OffsetDateTime;

/** General settings (FR-SET-03). {@code defaultLanguage} is {@code id} or {@code en}. */
public record GeneralSettings(String companyName, String tagFormat, String defaultLanguage, boolean hasLogo,
		OffsetDateTime updatedAt) {
}
