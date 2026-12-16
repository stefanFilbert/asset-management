package com.assethub.importing.internal;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.assethub.shared.spreadsheet.Csv;
import com.assethub.shared.web.Problems;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;

/**
 * The first sheet of an uploaded file, with typed cells: {@link String} (blank is ""), {@link BigDecimal},
 * {@link java.time.LocalDate} or {@link Boolean}. CSV cells are always text. Blank rows are left out.
 */
record Sheet(List<String> header, List<Row> rows) {

	/** {@code number} is the row number the spreadsheet shows; the header is row 1. */
	record Row(int number, List<Object> cells) {

		Object cell(int index) {
			return index < cells.size() ? cells.get(index) : "";
		}

		boolean blank() {
			return cells.stream().allMatch(c -> text(c).isEmpty());
		}
	}

	/** Cell as text, stripped; numbers without exponent or trailing zeros. */
	static String text(Object cell) {
		return switch (cell) {
			case BigDecimal n -> n.stripTrailingZeros().toPlainString();
			case null -> "";
			default -> cell.toString().strip();
		};
	}

	/** {@code .csv} files are read as CSV; anything else as an Excel workbook (.xlsx or .xls). */
	static Sheet read(String fileName, byte[] content) {
		var name = fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
		var raw = name.endsWith(".csv") ? csv(content) : workbook(content);
		if (raw.isEmpty()) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "The file has no header row.");
		}
		var header = raw.getFirst().stream().map(Sheet::text).toList();
		var rows = new ArrayList<Row>();
		for (int i = 1; i < raw.size(); i++) {
			var row = new Row(i + 1, raw.get(i));
			if (!row.blank()) rows.add(row);
		}
		return new Sheet(header, rows);
	}

	/** UTF-8 (what "CSV UTF-8" saves), else Windows-1252 (what plain "CSV" saves in Excel on Windows). */
	private static List<List<Object>> csv(byte[] content) {
		String text;
		try {
			text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
		}
		catch (CharacterCodingException e) {
			text = new String(content, Charset.forName("windows-1252"));
		}
		return Csv.read(text).stream().map(r -> List.<Object>copyOf(r)).toList();
	}

	private static List<List<Object>> workbook(byte[] content) {
		try (var book = WorkbookFactory.create(new ByteArrayInputStream(content))) {
			var sheet = book.getSheetAt(0);
			var rows = new ArrayList<List<Object>>();
			for (int r = 0; r <= sheet.getLastRowNum(); r++) {
				var row = sheet.getRow(r);
				var cells = new ArrayList<Object>();
				for (int c = 0; row != null && c < row.getLastCellNum(); c++) {
					var cell = row.getCell(c);
					cells.add(cell == null ? "" : value(cell, cell.getCellType()));
				}
				rows.add(cells);
			}
			return rows;
		}
		catch (Exception e) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "UNREADABLE_FILE", "The file is not a readable .xlsx, .xls or .csv file.");
		}
	}

	private static Object value(Cell cell, CellType type) {
		return switch (type) {
			case STRING -> cell.getStringCellValue().strip();
			case NUMERIC -> DateUtil.isCellDateFormatted(cell) ? cell.getLocalDateTimeCellValue().toLocalDate()
					: BigDecimal.valueOf(cell.getNumericCellValue());
			case BOOLEAN -> cell.getBooleanCellValue();
			case FORMULA -> value(cell, cell.getCachedFormulaResultType());
			case ERROR -> FormulaError.forInt(cell.getErrorCellValue()).getString(); // "#N/A": shows up as a bad value
			default -> "";
		};
	}

}
