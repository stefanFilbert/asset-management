package com.assethub.shared.spreadsheet;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * CSV for Excel: UTF-8 with BOM, quoted cells, and no cell that a spreadsheet would run as a formula. Reading accepts
 * what Excel saves, including the semicolon it uses where the comma is the decimal separator (Indonesian settings).
 */
public final class Csv {

	public static final String BOM = "﻿";

	private Csv() {
	}

	public static void writeRow(Writer out, List<?> cells) {
		try {
			for (int i = 0; i < cells.size(); i++) {
				if (i > 0) out.write(',');
				out.write(cell(cells.get(i)));
			}
			out.write("\r\n");
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** Text starting with = + - @ tab or CR gets a leading apostrophe (OWASP CSV injection); numbers stay numbers. */
	static String cell(Object value) {
		if (value == null) return "";
		var s = Objects.toString(value);
		if (!(value instanceof Number) && !s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
			s = "'" + s;
		}
		return "\"" + s.replace("\"", "\"\"") + "\"";
	}

	/**
	 * Rows of cells. A leading BOM is dropped; the delimiter is a semicolon when the first line has more semicolons than
	 * commas outside quotes, else a comma. Quoted cells may hold delimiters, line breaks and {@code ""} for a quote.
	 */
	public static List<List<String>> read(String text) {
		if (text.startsWith(BOM)) text = text.substring(1);
		char delimiter = delimiter(text);
		var rows = new ArrayList<List<String>>();
		var row = new ArrayList<String>();
		var cell = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (quoted) {
				if (c != '"') cell.append(c);
				else if (i + 1 < text.length() && text.charAt(i + 1) == '"') cell.append(text.charAt(++i));
				else quoted = false;
			}
			else if (c == '"') quoted = true;
			else if (c == delimiter) {
				row.add(cell.toString());
				cell.setLength(0);
			}
			else if (c == '\r' || c == '\n') {
				if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
				row.add(cell.toString());
				cell.setLength(0);
				rows.add(row);
				row = new ArrayList<>();
			}
			else cell.append(c);
		}
		if (!row.isEmpty() || !cell.isEmpty()) {
			row.add(cell.toString());
			rows.add(row);
		}
		return rows;
	}

	private static char delimiter(String text) {
		int commas = 0;
		int semicolons = 0;
		boolean quoted = false;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '"') quoted = !quoted;
			else if (!quoted && (c == '\r' || c == '\n')) break;
			else if (!quoted && c == ',') commas++;
			else if (!quoted && c == ';') semicolons++;
		}
		return semicolons > commas ? ';' : ',';
	}

}
