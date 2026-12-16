package com.assethub.importing.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetInput;
import com.assethub.asset.Currency;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import com.assethub.category.DepreciationMethod;

/**
 * Turns a spreadsheet row into an {@link AssetInput}, or into errors per column. Reads values the way people type
 * them in Indonesia (15.000.000, 31/12/2025) as well as plain ones; the asset module checks the rest when saving.
 */
final class RowParser {

	record Parsed(AssetInput input, List<ImportRowError> errors) {
	}

	private static final List<DateTimeFormatter> DATES = List.of("uuuu-M-d", "d/M/uuuu", "d-M-uuuu", "d.M.uuuu").stream()
		.map(p -> DateTimeFormatter.ofPattern(p).withResolverStyle(ResolverStyle.STRICT))
		.toList();

	/** 1.234.567,89 (Indonesian), 1,234,567.89 (English), or plain digits with , or . before the decimals. */
	private static final Pattern GROUPED_ID = Pattern.compile("\\d{1,3}(\\.\\d{3})+(,\\d+)?");

	private static final Pattern GROUPED_EN = Pattern.compile("\\d{1,3}(,\\d{3})+(\\.\\d+)?");

	private static final Pattern PLAIN = Pattern.compile("\\d+([.,]\\d+)?");

	private final Lookups lookups;

	private final long defaultCategoryId;

	private final Map<Long, Map<String, CustomField>> fieldsByCategory = new HashMap<>();

	private final Map<String, Integer> columns = new LinkedHashMap<>();

	/** {@code categories}: the import's category and its sub-categories, with their effective fields. */
	RowParser(Lookups lookups, long defaultCategoryId, List<CategoryDetail> categories, List<String> header) {
		this.lookups = lookups;
		this.defaultCategoryId = defaultCategoryId;
		categories.forEach(c -> fieldsByCategory.put(c.category().id(),
				c.fields().stream().collect(Collectors.toMap(CustomField::key, f -> f, (a, b) -> a))));
		for (int i = 0; i < header.size(); i++) {
			var key = header.get(i).toLowerCase(Locale.ROOT);
			if (!key.isEmpty()) columns.putIfAbsent(key, i);
		}
	}

	/** Problems with the header row: columns unknown or given twice, or no name column. Empty when it is fine. */
	static List<ImportRowError> checkHeader(List<String> header, Set<String> customKeys) {
		var errors = new ArrayList<ImportRowError>();
		var seen = new HashMap<String, Integer>();
		for (var raw : header) {
			var key = raw.toLowerCase(Locale.ROOT);
			if (key.isEmpty()) continue;
			if (seen.merge(key, 1, Integer::sum) == 2) {
				errors.add(new ImportRowError(1, raw, "DUPLICATE_COLUMN", "The column " + raw + " appears more than once."));
			}
			boolean known = Column.of(key).isPresent()
					|| key.startsWith(Column.CUSTOM) && customKeys.contains(key.substring(Column.CUSTOM.length()));
			if (!known) {
				errors.add(new ImportRowError(1, raw, "UNKNOWN_COLUMN", "Unknown column " + raw + ". Use the template's headers."));
			}
		}
		if (!seen.containsKey(Column.NAME.key)) {
			errors.add(new ImportRowError(1, Column.NAME.key, "MISSING_COLUMN", "The name column is missing."));
		}
		return errors;
	}

	Parsed parse(Sheet.Row row) {
		var p = new RowContext(row);
		Long categoryId = defaultCategoryId;
		var categoryText = p.text(Column.CATEGORY);
		if (categoryText != null) {
			categoryId = p.lookup(Column.CATEGORY, lookups.categories.find(categoryText), "category " + categoryText);
		}
		var name = p.text(Column.NAME);
		if (name == null) {
			p.error(Column.NAME.key, "REQUIRED", "A name is required.");
		}
		var input = new AssetInput(categoryId == null ? 0 : categoryId, name, p.text(Column.BRAND), p.text(Column.MODEL),
				p.text(Column.SERIAL), p.text(Column.HOSTNAME), p.choice(Column.CONDITION, AssetCondition.class, AssetCondition.GOOD),
				p.locationId(), p.departmentId(), p.money(Column.PURCHASE_COST), p.choice(Column.PURCHASE_CURRENCY, Currency.class, Currency.IDR),
				p.date(Column.PURCHASE_DATE), p.text(Column.VENDOR),
				p.text(Column.PO_NUMBER), p.date(Column.WARRANTY_END),
				p.choice(Column.DEPRECIATION_METHOD, DepreciationMethod.class, null), p.months(),
				categoryId == null ? Map.of() : p.customFields(fieldsByCategory.get(categoryId)));
		return p.errors.isEmpty() ? new Parsed(input, List.of()) : new Parsed(null, p.errors);
	}

	/** Reading one row; collects its errors. */
	private final class RowContext {

		final Sheet.Row row;

		final List<ImportRowError> errors = new ArrayList<>();

		RowContext(Sheet.Row row) {
			this.row = row;
		}

		void error(String column, String code, String detail) {
			errors.add(new ImportRowError(row.number(), column, code, detail));
		}

		Object cell(String key) {
			var index = columns.get(key);
			return index == null ? "" : row.cell(index);
		}

		/** Stripped text, or null when blank. */
		String text(Column column) {
			var s = Sheet.text(cell(column.key));
			if (s.isEmpty()) return null;
			if (column.maxLength > 0 && s.length() > column.maxLength) {
				error(column.key, "TOO_LONG", "At most " + column.maxLength + " characters.");
			}
			return s;
		}

		Long lookup(Column column, Lookups.Found found, String what) {
			if (found.error() != null) {
				error(column.key, found.error(), found.error().equals("AMBIGUOUS")
						? "More than one " + what + "; use the code or full path." : "No active " + what + ".");
			}
			return found.id();
		}

		Long locationId() {
			var s = text(Column.LOCATION);
			return s == null ? null : lookup(Column.LOCATION, lookups.location(s), "location " + s);
		}

		Long departmentId() {
			var s = text(Column.DEPARTMENT);
			return s == null ? null : lookup(Column.DEPARTMENT, lookups.departments.find(s), "department " + s);
		}

		<E extends Enum<E>> E choice(Column column, Class<E> type, E blank) {
			var s = text(column);
			if (s == null) return blank;
			try {
				return Enum.valueOf(type, s.toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_"));
			}
			catch (IllegalArgumentException e) {
				error(column.key, "NOT_AN_OPTION", "Use one of " + Arrays.toString(type.getEnumConstants()) + ".");
				return blank;
			}
		}

		BigDecimal money(Column column) {
			var value = cell(column.key);
			if (Sheet.text(value).isEmpty()) return null;
			var n = number(value);
			if (n == null || n.signum() < 0 || n.scale() > 2 || n.precision() - n.scale() > 16) {
				error(column.key, "NOT_AMOUNT", "Use an amount of at least 0 with at most 2 decimals.");
				return null;
			}
			return n;
		}

		Integer months() {
			var value = cell(Column.USEFUL_LIFE_MONTHS.key);
			if (Sheet.text(value).isEmpty()) return null;
			var n = number(value);
			if (n == null || n.scale() > 0 || n.compareTo(BigDecimal.ONE) < 0 || n.compareTo(BigDecimal.valueOf(600)) > 0) {
				error(Column.USEFUL_LIFE_MONTHS.key, "NOT_MONTHS", "Use whole months from 1 to 600.");
				return null;
			}
			return n.intValueExact();
		}

		LocalDate date(Column column) {
			var value = cell(column.key);
			if (Sheet.text(value).isEmpty()) return null;
			var d = RowParser.date(value);
			if (d == null) error(column.key, "NOT_DATE", "Use a date cell, YYYY-MM-DD or DD/MM/YYYY.");
			return d;
		}

		/**
		 * Non-blank {@code custom.<key>} cells, converted to what the category's field type expects. Missing required
		 * fields are reported here too, so a row with other errors shows them all at once; lengths are left to the
		 * category's validator, which runs when the asset is saved.
		 */
		Map<String, Object> customFields(Map<String, CustomField> fields) {
			var values = new LinkedHashMap<String, Object>();
			var given = new HashSet<String>();
			columns.keySet().stream().filter(k -> k.startsWith(Column.CUSTOM)).forEach(column -> {
				var value = cell(column);
				if (Sheet.text(value).isEmpty()) return;
				var key = column.substring(Column.CUSTOM.length());
				given.add(key);
				var field = fields.get(key);
				if (field == null) {
					error(column, "UNKNOWN_FIELD", "This row's category has no field " + key + ".");
					return;
				}
				Object converted = switch (field.type()) {
					case NUMBER -> number(value);
					case DATE -> {
						var d = RowParser.date(value);
						yield d == null ? null : d.toString();
					}
					case BOOLEAN -> bool(value);
					case DROPDOWN -> field.options().stream().filter(o -> o.equalsIgnoreCase(Sheet.text(value))).findFirst().orElse(null);
					case TEXT, ENCRYPTED_TEXT -> Sheet.text(value);
				};
				if (converted == null) {
					error(column, switch (field.type()) {
						case NUMBER -> "NOT_NUMBER";
						case DATE -> "NOT_DATE";
						case BOOLEAN -> "NOT_BOOLEAN";
						default -> "NOT_AN_OPTION";
					}, field.type() == CustomFieldType.DROPDOWN
							? "Use one of " + field.options() + "." : "Not a valid " + field.type().name().toLowerCase(Locale.ROOT) + ".");
					return;
				}
				values.put(key, converted);
			});
			fields.values().stream()
				.filter(f -> f.required() && !given.contains(f.key()))
				.forEach(f -> error(Column.CUSTOM + f.key(), "REQUIRED", f.label() + " is required."));
			return values;
		}
	}

	/** A number cell, or text such as 15.000.000, 15,000,000.50, 2,5 or 2.5 (an "Rp" prefix is allowed). */
	static BigDecimal number(Object value) {
		if (value instanceof BigDecimal n) return plain(n);
		var s = Sheet.text(value).replaceFirst("(?i)^rp\\.?", "").replaceAll("[\\s\\u00a0]", "");
		if (GROUPED_ID.matcher(s).matches()) s = s.replace(".", "").replace(',', '.');
		else if (GROUPED_EN.matcher(s).matches()) s = s.replace(",", "");
		else if (PLAIN.matcher(s).matches()) s = s.replace(',', '.');
		else return null;
		return plain(new BigDecimal(s));
	}

	/** Without trailing zeros, so 48.0 counts as whole, and never with an exponent. */
	private static BigDecimal plain(BigDecimal n) {
		var stripped = n.stripTrailingZeros();
		return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
	}

	/** A date cell, or text as YYYY-MM-DD, DD/MM/YYYY, DD-MM-YYYY or DD.MM.YYYY. */
	static LocalDate date(Object value) {
		if (value instanceof LocalDate d) return d;
		var s = Sheet.text(value);
		for (var f : DATES) {
			try {
				return LocalDate.parse(s, f);
			}
			catch (DateTimeParseException e) {
				// try the next format
			}
		}
		return null;
	}

	static Boolean bool(Object value) {
		if (value instanceof Boolean b) return b;
		return switch (Sheet.text(value).toLowerCase(Locale.ROOT)) {
			case "true", "yes", "ya", "y", "1" -> true;
			case "false", "no", "tidak", "n", "0" -> false;
			default -> null;
		};
	}

}
