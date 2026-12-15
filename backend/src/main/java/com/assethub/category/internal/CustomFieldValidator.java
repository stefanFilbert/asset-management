package com.assethub.category.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.assethub.category.CustomField;

/** Checks custom-field values against their definitions and normalises them (FR-ADD-04). No Spring, no database. */
public final class CustomFieldValidator {

	static final int MAX_TEXT = 2000;

	private CustomFieldValidator() {
	}

	/** Normalised values (blank values dropped), or per-key error codes. */
	public record Result(Map<String, Object> values, Map<String, String> errors) {
	}

	static Result validate(List<CustomField> fields, Map<String, ?> input) {
		var values = new LinkedHashMap<String, Object>();
		var errors = new TreeMap<String, String>();
		var byKey = new LinkedHashMap<String, CustomField>();
		fields.forEach(f -> byKey.put(f.key(), f));

		input.keySet().stream().filter(k -> !byKey.containsKey(k)).forEach(k -> errors.put(k, "UNKNOWN_FIELD"));

		for (var field : byKey.values()) {
			Object raw = input.get(field.key());
			if (raw == null || raw instanceof String s && s.isBlank()) {
				if (field.required()) {
					errors.put(field.key(), "REQUIRED");
				}
				continue;
			}
			try {
				values.put(field.key(), convert(field, raw));
			}
			catch (IllegalArgumentException e) {
				errors.put(field.key(), e.getMessage());
			}
		}
		return new Result(values, errors);
	}

	private static Object convert(CustomField field, Object raw) {
		return switch (field.type()) {
			case TEXT, ENCRYPTED_TEXT -> {
				if (!(raw instanceof String s)) throw new IllegalArgumentException("NOT_TEXT");
				if (s.strip().length() > MAX_TEXT) throw new IllegalArgumentException("TOO_LONG");
				yield s.strip();
			}
			case NUMBER -> {
				try {
					yield raw instanceof Number n ? new BigDecimal(n.toString()) : new BigDecimal(String.valueOf(raw).strip());
				}
				catch (NumberFormatException e) {
					throw new IllegalArgumentException("NOT_NUMBER");
				}
			}
			case DATE -> {
				try {
					yield LocalDate.parse(String.valueOf(raw).strip()).toString();
				}
				catch (DateTimeParseException e) {
					throw new IllegalArgumentException("NOT_DATE");
				}
			}
			case DROPDOWN -> {
				var s = String.valueOf(raw).strip();
				if (!(raw instanceof String) || !field.options().contains(s)) throw new IllegalArgumentException("NOT_AN_OPTION");
				yield s;
			}
			case BOOLEAN -> {
				if (raw instanceof Boolean b) yield b;
				var s = String.valueOf(raw).strip();
				if (s.equalsIgnoreCase("true") || s.equalsIgnoreCase("false")) yield Boolean.parseBoolean(s); // CSV import
				throw new IllegalArgumentException("NOT_BOOLEAN");
			}
		};
	}

}
