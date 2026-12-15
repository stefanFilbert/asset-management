package com.assethub.shared.spreadsheet;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.StringWriter;
import java.math.BigDecimal;
import java.util.Arrays;

import org.junit.jupiter.api.Test;

class CsvTest {

	@Test
	void quotesAndDefusesFormulas() {
		var out = new StringWriter();
		Csv.writeRow(out, Arrays.asList("plain", "say \"hi\"", "=HYPERLINK(\"x\")", "-1+1", "@SUM(A1)", null, new BigDecimal("-5.50")));
		assertThat(out).hasToString("\"plain\",\"say \"\"hi\"\"\",\"'=HYPERLINK(\"\"x\"\")\",\"'-1+1\",\"'@SUM(A1)\",,\"-5.50\"\r\n");
	}

}
