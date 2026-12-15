package com.assethub.shared.spreadsheet;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.List;
import java.util.Objects;

/** CSV for Excel: UTF-8 with BOM, quoted cells, and no cell that a spreadsheet would run as a formula. */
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

}
