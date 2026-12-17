package com.assethub.depreciation.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;

import com.assethub.category.DepreciationMethod;
import org.junit.jupiter.api.Test;

/** SRS §10 acceptance 5: correct book values for straight-line and declining-balance test cases. */
class DepreciationCalculatorTest {

	private static final BigDecimal COST = new BigDecimal("12000000.00");

	@Test
	void straightLineSpreadsTheCostEvenlyOverTheUsefulLife() {
		// tax group 1: 4 years
		var b = new DepreciationCalculator.Basis(COST, LocalDate.of(2026, 1, 20), DepreciationMethod.STRAIGHT_LINE, 48);
		var lines = run(b, YearMonth.of(2025, 12), YearMonth.of(2030, 2));

		assertThat(lines).doesNotContainKey(YearMonth.of(2025, 12)).doesNotContainKeys(YearMonth.of(2030, 1), YearMonth.of(2030, 2));
		assertThat(lines).hasSize(48);
		assertThat(lines.values()).allSatisfy(l -> assertThat(l.amount()).isEqualByComparingTo("250000"));
		assertThat(lines.get(YearMonth.of(2026, 12)).bookValue()).isEqualByComparingTo("9000000");
		assertThat(lines.get(YearMonth.of(2029, 12)).bookValue()).isEqualByComparingTo("0");
	}

	@Test
	void straightLineRoundingEndsAtExactlyZero() {
		var b = new DepreciationCalculator.Basis(new BigDecimal("1000.00"), LocalDate.of(2026, 3, 1), DepreciationMethod.STRAIGHT_LINE, 3);
		var lines = run(b, YearMonth.of(2026, 3), YearMonth.of(2026, 5));
		assertThat(lines.values().stream().map(DepreciationCalculator.Line::amount).toList())
			.extracting(BigDecimal::toPlainString).containsExactly("333.33", "333.34", "333.33");
		assertThat(lines.get(YearMonth.of(2026, 5)).bookValue()).isEqualByComparingTo("0");
	}

	@Test
	void decliningBalanceUsesTwiceTheRateOnTheBookValueAtTheStartOfEachYear() {
		// tax group 1: 50 % a year; the rest is written off in the last month of the 4 years
		var b = new DepreciationCalculator.Basis(COST, LocalDate.of(2026, 1, 5), DepreciationMethod.DECLINING_BALANCE, 48);
		var lines = run(b, YearMonth.of(2026, 1), YearMonth.of(2030, 1));

		assertThat(lines.get(YearMonth.of(2026, 1)).amount()).isEqualByComparingTo("500000");
		assertThat(lines.get(YearMonth.of(2026, 12)).bookValue()).isEqualByComparingTo("6000000");
		assertThat(lines.get(YearMonth.of(2027, 1)).amount()).isEqualByComparingTo("250000");
		assertThat(lines.get(YearMonth.of(2027, 12)).bookValue()).isEqualByComparingTo("3000000");
		assertThat(lines.get(YearMonth.of(2028, 12)).bookValue()).isEqualByComparingTo("1500000");
		assertThat(lines.get(YearMonth.of(2029, 11)).amount()).isEqualByComparingTo("62500");
		assertThat(lines.get(YearMonth.of(2029, 12)).amount()).isEqualByComparingTo("812500");
		assertThat(lines.get(YearMonth.of(2029, 12)).bookValue()).isEqualByComparingTo("0");
		assertThat(lines).doesNotContainKey(YearMonth.of(2030, 1));
	}

	@Test
	void decliningBalanceBoughtMidYearCountsOnlyTheMonthsOwned() {
		// tax group 2: 8 years, 25 % a year
		var b = new DepreciationCalculator.Basis(COST, LocalDate.of(2026, 7, 31), DepreciationMethod.DECLINING_BALANCE, 96);
		var lines = run(b, YearMonth.of(2026, 1), YearMonth.of(2027, 1));

		assertThat(lines).hasSize(7);
		assertThat(lines.get(YearMonth.of(2026, 7)).amount()).isEqualByComparingTo("250000");
		assertThat(lines.get(YearMonth.of(2026, 12)).bookValue()).isEqualByComparingTo("10500000");
		assertThat(lines.get(YearMonth.of(2027, 1)).amount()).isEqualByComparingTo("218750");
	}

	@Test
	void catchingUpGivesTheSameOpeningAsCalculatingEveryMonth() {
		var b = new DepreciationCalculator.Basis(new BigDecimal("8765432.10"), LocalDate.of(2023, 4, 2), DepreciationMethod.DECLINING_BALANCE, 96);
		var lines = run(b, YearMonth.of(2023, 4), YearMonth.of(2026, 11));
		var o = DepreciationCalculator.opening(b, YearMonth.of(2026, 10));
		assertThat(o.accumulated()).isEqualByComparingTo(lines.get(YearMonth.of(2026, 10)).accumulated());
		assertThat(o.yearOpening()).isEqualByComparingTo(lines.get(YearMonth.of(2025, 12)).accumulated());
		assertThat(DepreciationCalculator.month(b, YearMonth.of(2026, 11), o.accumulated(), o.yearOpening()))
			.isEqualTo(lines.get(YearMonth.of(2026, 11)));

		var december = DepreciationCalculator.opening(b, YearMonth.of(2025, 12));
		assertThat(december.yearOpening()).isEqualByComparingTo(december.accumulated());
	}

	@Test
	void aChangedCostIsSpreadOverTheMonthsLeft() {
		var b = new DepreciationCalculator.Basis(new BigDecimal("1200.00"), LocalDate.of(2026, 1, 1), DepreciationMethod.STRAIGHT_LINE, 12);
		// 6 months at 100 stored, then the cost is corrected to 1800: 1200 left over 6 months
		var line = DepreciationCalculator.month(b.withCost(new BigDecimal("1800.00")), YearMonth.of(2026, 7), new BigDecimal("600.00"), BigDecimal.ZERO);
		assertThat(line.amount()).isEqualByComparingTo("200");
		assertThat(line.bookValue()).isEqualByComparingTo("1000");
	}

	/** Every month from {@code from} to {@code to} as the monthly run calculates it. */
	private static Map<YearMonth, DepreciationCalculator.Line> run(DepreciationCalculator.Basis b, YearMonth from, YearMonth to) {
		var lines = new LinkedHashMap<YearMonth, DepreciationCalculator.Line>();
		var accumulated = BigDecimal.ZERO;
		var yearOpening = BigDecimal.ZERO;
		for (var m = from; !m.isAfter(to); m = m.plusMonths(1)) {
			if (m.getMonthValue() == 1) yearOpening = accumulated;
			var line = DepreciationCalculator.month(b, m, accumulated, yearOpening);
			if (line != null) {
				lines.put(m, line);
				accumulated = line.accumulated();
			}
		}
		return lines;
	}

}
