package com.assethub.importing.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import com.assethub.category.CategoryDetail;
import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import com.assethub.organisation.DepartmentView;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * The import template (FR-ADD-10) as an .xlsx workbook: an "Assets" sheet with the headers, a "Help" sheet that
 * explains each column in English and Indonesian, and a "Lists" sheet with the codes and paths rows may use.
 * Excel, not CSV, because Excel with Indonesian settings splits CSV on semicolons and drops leading zeros.
 */
final class ImportTemplate {

	private ImportTemplate() {
	}

	/** Custom fields of the category and its sub-categories, each key once, parents' first. */
	static List<CustomField> customFields(List<CategoryDetail> categories) {
		var byKey = new LinkedHashMap<String, CustomField>();
		categories.forEach(c -> c.fields().forEach(f -> byKey.putIfAbsent(f.key(), f)));
		return List.copyOf(byKey.values());
	}

	/** {@code categories}: the template's category first, then its sub-categories. */
	static byte[] write(List<CategoryDetail> categories, Set<String> locationPaths, List<DepartmentView> departments) {
		try (var book = new XSSFWorkbook(); var out = new ByteArrayOutputStream()) {
			var bold = book.createCellStyle();
			var font = book.createFont();
			font.setBold(true);
			bold.setFont(font);
			var text = book.createCellStyle();
			text.setDataFormat(book.createDataFormat().getFormat("@"));
			var date = book.createCellStyle();
			date.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));

			var fields = customFields(categories);
			var assets = book.createSheet("Assets");
			var header = new ArrayList<String>();
			var styles = new ArrayList<CellStyle>();
			for (var c : Column.values()) {
				header.add(c.key);
				styles.add(switch (c) {
					case PURCHASE_DATE, WARRANTY_END -> date;
					case PURCHASE_COST, USEFUL_LIFE_MONTHS -> null;
					default -> text;
				});
			}
			for (var f : fields) {
				header.add(Column.CUSTOM + f.key());
				styles.add(switch (f.type()) {
					case DATE -> date;
					case NUMBER, BOOLEAN -> null;
					default -> text;
				});
			}
			row(assets, 0, bold, header.toArray());
			for (int i = 0; i < header.size(); i++) {
				assets.setColumnWidth(i, 18 * 256);
				if (styles.get(i) != null) assets.setDefaultColumnStyle(i, styles.get(i));
			}
			assets.createFreezePane(0, 1);

			var help = book.createSheet("Help");
			row(help, 0, bold, "Column", "Required", "Description", "Keterangan", "Allowed values");
			int r = 1;
			var root = categories.getFirst().category();
			for (var c : Column.values()) {
				var allowed = switch (c) {
					case CATEGORY -> "Lists sheet (default " + root.code() + ")";
					case LOCATION, DEPARTMENT -> "Lists sheet";
					default -> "";
				};
				row(help, r++, null, c.key, c == Column.NAME ? "yes" : "", c.help, c.helpId, allowed);
			}
			for (var f : fields) {
				var owners = categories.stream().filter(c -> c.fields().stream().anyMatch(x -> x.key().equals(f.key())))
					.map(c -> c.category().code()).toList();
				var only = owners.size() < categories.size() ? String.join(", ", owners) + "." : "";
				row(help, r++, null, Column.CUSTOM + f.key(), f.required() ? "yes" : "",
						f.label() + " (" + describe(f.type()) + ")." + (only.isEmpty() ? "" : " Only for: " + only),
						f.label() + " (" + describeId(f.type()) + ")." + (only.isEmpty() ? "" : " Hanya untuk: " + only),
						f.type() == CustomFieldType.DROPDOWN ? String.join(", ", f.options()) : "");
			}
			for (int i = 0; i < 5; i++) help.setColumnWidth(i, (i < 2 ? 20 : 60) * 256);
			help.createFreezePane(0, 1);

			var lists = book.createSheet("Lists");
			row(lists, 0, bold, "category", "", "", "location", "", "department", "");
			var locations = List.copyOf(locationPaths);
			int rows = Math.max(categories.size(), Math.max(locations.size(), departments.size()));
			for (int i = 0; i < rows; i++) {
				var c = i < categories.size() ? categories.get(i).category() : null;
				var d = i < departments.size() ? departments.get(i) : null;
				row(lists, i + 1, null, c == null ? "" : c.code(), c == null ? "" : c.name(), "",
						i < locations.size() ? locations.get(i) : "", "", d == null ? "" : d.code(), d == null ? "" : d.name());
			}
			for (int i = 0; i < 7; i++) lists.setColumnWidth(i, (i == 3 ? 50 : i == 2 || i == 4 ? 3 : 20) * 256);
			lists.createFreezePane(0, 1);

			book.write(out);
			return out.toByteArray();
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static void row(Sheet sheet, int index, CellStyle style, Object... values) {
		var row = sheet.createRow(index);
		for (int i = 0; i < values.length; i++) {
			var cell = row.createCell(i);
			cell.setCellValue(String.valueOf(values[i])); // always text: nothing here runs as a formula
			if (style != null) cell.setCellStyle(style);
		}
	}

	private static String describe(CustomFieldType type) {
		return switch (type) {
			case TEXT -> "text";
			case NUMBER -> "number";
			case DATE -> "date";
			case DROPDOWN -> "one of the allowed values";
			case BOOLEAN -> "yes or no";
			case ENCRYPTED_TEXT -> "text, stored encrypted";
		};
	}

	private static String describeId(CustomFieldType type) {
		return switch (type) {
			case TEXT -> "teks";
			case NUMBER -> "angka";
			case DATE -> "tanggal";
			case DROPDOWN -> "salah satu nilai yang diizinkan";
			case BOOLEAN -> "ya atau tidak";
			case ENCRYPTED_TEXT -> "teks, disimpan terenkripsi";
		};
	}

}
