package com.assethub.depreciation.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;

import com.assethub.category.DepreciationMethod;

/**
 * Monthly depreciation (FR-DPR-01), with no residual value, following PMK 72/2023:
 * <ul>
 * <li>Depreciation starts in the month of purchase, with a full month.</li>
 * <li>Straight line: what is left of the cost, spread evenly over the months left. With unchanged inputs every month
 * is cost / useful life; a changed cost or life applies from the month calculated next.</li>
 * <li>Declining balance: twice the straight-line rate (50 %, 25 %, 12.5 % or 10 % a year for tax groups 1–4) on the
 * book value at the start of the calendar year, one twelfth each month.</li>
 * <li>In the last month of the useful life the remaining book value is written off at once.</li>
 * </ul>
 * Amounts are rounded half up to 2 decimals.
 */
final class DepreciationCalculator {

	private static final BigDecimal TWELVE = BigDecimal.valueOf(12);

	private DepreciationCalculator() {
	}

	/** What depreciates: the asset's cost, purchase date, method and useful life. */
	record Basis(BigDecimal cost, LocalDate purchaseDate, DepreciationMethod method, int lifeMonths) {

		boolean depreciates() {
			return cost != null && cost.signum() > 0 && purchaseDate != null && lifeMonths > 0
					&& (method == DepreciationMethod.STRAIGHT_LINE || method == DepreciationMethod.DECLINING_BALANCE);
		}

		YearMonth start() {
			return YearMonth.from(purchaseDate);
		}

		Basis withCost(BigDecimal newCost) {
			return new Basis(newCost, purchaseDate, method, lifeMonths);
		}

	}

	record Line(BigDecimal amount, BigDecimal accumulated, BigDecimal bookValue) {
	}

	/**
	 * The entry for {@code month}, or null when nothing depreciates in it (not bought yet, or nothing left).
	 * {@code opening} is the accumulated depreciation at the end of the month before; {@code yearOpening} the
	 * accumulated depreciation at the end of the previous December (zero in the year of purchase).
	 */
	static Line month(Basis b, YearMonth month, BigDecimal opening, BigDecimal yearOpening) {
		long elapsed = b.start().until(month, ChronoUnit.MONTHS);
		var remaining = b.cost().subtract(opening);
		if (elapsed < 0 || remaining.signum() <= 0) {
			return null;
		}
		BigDecimal amount;
		if (elapsed >= b.lifeMonths() - 1) {
			amount = remaining;
		}
		else if (b.method() == DepreciationMethod.STRAIGHT_LINE) {
			amount = remaining.divide(BigDecimal.valueOf(b.lifeMonths() - elapsed), 2, RoundingMode.HALF_UP);
		}
		else {
			// yearly rate 2 / years = 24 / months; one twelfth a month
			var yearBook = b.cost().subtract(yearOpening);
			amount = yearBook.multiply(BigDecimal.valueOf(24))
				.divide(BigDecimal.valueOf(b.lifeMonths()).multiply(TWELVE), 2, RoundingMode.HALF_UP)
				.min(remaining);
		}
		var accumulated = opening.add(amount);
		return new Line(amount, accumulated, b.cost().subtract(accumulated));
	}

	/** Accumulated depreciation at the end of {@code end}, from the purchase month on, as if every month had been calculated. */
	static Opening opening(Basis b, YearMonth end) {
		var accumulated = BigDecimal.ZERO;
		var yearOpening = BigDecimal.ZERO;
		for (var m = b.start(); !m.isAfter(end); m = m.plusMonths(1)) {
			if (m.getMonthValue() == 1) {
				yearOpening = accumulated;
			}
			var line = month(b, m, accumulated, yearOpening);
			if (line == null) {
				break;
			}
			accumulated = line.accumulated();
		}
		return new Opening(accumulated, end.getMonthValue() == 12 ? accumulated : yearOpening);
	}

	/**
	 * {@code accumulated} at the end of a month, and {@code yearOpening} as {@link #month} needs it for the month
	 * after.
	 */
	record Opening(BigDecimal accumulated, BigDecimal yearOpening) {
	}

}
