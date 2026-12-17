package com.assethub.depreciation.internal;

import java.util.List;

/**
 * Calculated months, newest first. {@code nextPeriod} is the month Calculate would do now: null while the latest
 * month is still open (calculate it again or close it) or when the next month has not ended. {@code lastEnded} is
 * the latest month that has ended, the default for the very first run.
 */
public record DepreciationOverview(List<PeriodView> periods, String nextPeriod, String lastEnded) {
}
