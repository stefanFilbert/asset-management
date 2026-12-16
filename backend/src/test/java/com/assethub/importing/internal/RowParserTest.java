package com.assethub.importing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class RowParserTest {

	@Test
	void readsNumbersAsPeopleTypeThem() {
		assertThat(RowParser.number("15.000.000")).isEqualByComparingTo("15000000");
		assertThat(RowParser.number("Rp 15.000.000,50")).isEqualByComparingTo("15000000.50");
		assertThat(RowParser.number("15,000,000.50")).isEqualByComparingTo("15000000.50");
		assertThat(RowParser.number("2,5")).isEqualByComparingTo("2.5");
		assertThat(RowParser.number("2.5")).isEqualByComparingTo("2.5");
		assertThat(RowParser.number(new BigDecimal("48.0"))).hasToString("48");
		assertThat(RowParser.number(BigDecimal.valueOf(1.5e7))).hasToString("15000000");
		assertThat(RowParser.number("12a")).isNull();
		assertThat(RowParser.number("-5")).isNull();
	}

	@Test
	void readsIsoAndIndonesianDates() {
		var d = LocalDate.of(2025, 12, 31);
		assertThat(RowParser.date("2025-12-31")).isEqualTo(d);
		assertThat(RowParser.date("31/12/2025")).isEqualTo(d);
		assertThat(RowParser.date("31-12-2025")).isEqualTo(d);
		assertThat(RowParser.date(d)).isEqualTo(d);
		assertThat(RowParser.date("31/02/2025")).isNull();
		assertThat(RowParser.date("12/31/2025")).isNull();
	}

	@Test
	void headerMustUseKnownColumnsOnce() {
		assertThat(RowParser.checkHeader(List.of("Name", "serial", "custom.ram_gb", ""), Set.of("ram_gb"))).isEmpty();
		assertThat(RowParser.checkHeader(List.of("serial", "serial", "ram_gb", "custom.cpu"), Set.of("ram_gb")))
			.extracting(ImportRowError::column, ImportRowError::code)
			.containsExactly(tuple("serial", "DUPLICATE_COLUMN"),
					tuple("ram_gb", "UNKNOWN_COLUMN"),
					tuple("custom.cpu", "UNKNOWN_COLUMN"),
					tuple("name", "MISSING_COLUMN"));
	}

}
