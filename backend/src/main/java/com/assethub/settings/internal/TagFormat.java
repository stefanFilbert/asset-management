package com.assethub.settings.internal;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Asset tag format (FR-SET-03), for example {@code {PREFIX}-{NNNNN}} or {@code {PREFIX}/{YYYY}/{NNNN}}. Tokens:
 * {@code {PREFIX}} (the category's tag prefix, required), {@code {N…}} (the number, 3–8 digits, required),
 * {@code {YYYY}} and {@code {YY}} (the year the tag is made). Other characters are kept as they are and may be
 * A–Z, 0–9, '-', '.' and '_' so tags stay valid in QR URLs. The counter is per category and never resets.
 */
public final class TagFormat {

	/** The tag column is 32 characters; a tag prefix is at most 16. */
	static final int MAX_TAG = 32;

	private static final Pattern TOKEN = Pattern.compile("\\{(PREFIX|YYYY|YY|N+)}|([A-Z0-9._-])");

	private static final List<String> SEPARATORS = List.of("-", ".", "_");

	private final List<String> parts;

	private TagFormat(List<String> parts) {
		this.parts = parts;
	}

	/** Throws {@link IllegalArgumentException} with the reason when the format is not valid. */
	public static TagFormat parse(String format) {
		if (format == null || format.isBlank()) {
			throw new IllegalArgumentException("The format is empty.");
		}
		var parts = new ArrayList<String>();
		var m = TOKEN.matcher(format);
		int at = 0;
		while (at < format.length()) {
			if (!m.find(at) || m.start() != at) {
				throw new IllegalArgumentException("Unknown text at position " + (at + 1) + ": use {PREFIX}, {NNNNN}, {YYYY}, {YY}, A–Z, 0–9, '-', '.' or '_'.");
			}
			parts.add(m.group(1) != null ? "{" + m.group(1) + "}" : m.group(2));
			at = m.end();
		}
		var f = new TagFormat(parts);
		if (parts.stream().filter("{PREFIX}"::equals).count() != 1) {
			throw new IllegalArgumentException("Use {PREFIX} exactly once.");
		}
		var numbers = parts.stream().filter(p -> p.startsWith("{N")).toList();
		if (numbers.size() != 1) {
			throw new IllegalArgumentException("Use one number token, for example {NNNNN}.");
		}
		int digits = numbers.getFirst().length() - 2;
		if (digits < 3 || digits > 8) {
			throw new IllegalArgumentException("The number needs 3 to 8 digits.");
		}
		// Prefixes may end in a digit, so a separator keeps AB + 100001 and AB1 + 00001 apart.
		int prefix = parts.indexOf("{PREFIX}");
		if (prefix + 1 < parts.size() && !SEPARATORS.contains(parts.get(prefix + 1))
				|| prefix > 0 && !SEPARATORS.contains(parts.get(prefix - 1))) {
			throw new IllegalArgumentException("Put '-', '.' or '_' next to {PREFIX}.");
		}
		if (f.render("X".repeat(16), 1, LocalDate.of(2000, 1, 1)).length() > MAX_TAG) {
			throw new IllegalArgumentException("Tags in this format can be longer than " + MAX_TAG + " characters.");
		}
		return f;
	}

	public String render(String prefix, long seq, LocalDate date) {
		var tag = new StringBuilder();
		for (var p : parts) {
			switch (p) {
				case "{PREFIX}" -> tag.append(prefix);
				case "{YYYY}" -> tag.append(date.getYear());
				case "{YY}" -> tag.append("%02d".formatted(date.getYear() % 100));
				default -> tag.append(p.startsWith("{N") ? ("%0" + (p.length() - 2) + "d").formatted(seq) : p);
			}
		}
		return tag.toString();
	}

}
