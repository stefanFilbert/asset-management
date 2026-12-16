package com.assethub.importing.internal;

/**
 * One problem in the file. {@code row} is the row number the spreadsheet shows (the header is row 1); {@code column}
 * is the header, or null when the whole row is meant. The UI shows {@code code}; {@code detail} is English fallback.
 */
public record ImportRowError(int row, String column, String code, String detail) {
}
