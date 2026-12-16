package com.assethub.shared.spreadsheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class CsvTest {

	@Test
	void quotesAndDefusesFormulas() {
		var out = new StringWriter();
		Csv.writeRow(out, Arrays.asList("plain", "say \"hi\"", "=HYPERLINK(\"x\")", "-1+1", "@SUM(A1)", null, new BigDecimal("-5.50")));
		assertThat(out).hasToString("\"plain\",\"say \"\"hi\"\"\",\"'=HYPERLINK(\"\"x\"\")\",\"'-1+1\",\"'@SUM(A1)\",,\"-5.50\"\r\n");
	}

	@Test
	void readsWhatItWrites() {
		var out = new StringWriter();
		out.write(Csv.BOM);
		Csv.writeRow(out, Arrays.asList("a,b", "two\nlines", "say \"hi\"", null));
		Csv.writeRow(out, List.of("x"));
		assertThat(Csv.read(out.toString())).containsExactly(List.of("a,b", "two\nlines", "say \"hi\"", ""), List.of("x"));
	}

	@Test
	void takesSemicolonsFromExcelWithIndonesianSettings() {
		assertThat(Csv.read("name;cost\nLaptop;1.500,50\n\nDesk;\"a;b\"")).containsExactly(List.of("name", "cost"),
				List.of("Laptop", "1.500,50"), List.of(""), List.of("Desk", "a;b"));
		assertThat(Csv.read("name,note\nLaptop,\"x;y;z\"\r\n")).containsExactly(List.of("name", "note"), List.of("Laptop", "x;y;z"));
	}

}
