package com.assethub.depreciation.internal;

import java.time.YearMonth;

import com.assethub.shared.time.AppTime;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** On the 1st of every month, calculates the month that just ended (FR-DPR-02). Finance reviews and closes it. */
@Component
class DepreciationJob {

	private static final Logger log = LoggerFactory.getLogger(DepreciationJob.class);

	private final DepreciationService service;

	DepreciationJob(DepreciationService service) {
		this.service = service;
	}

	@Scheduled(cron = "0 0 2 1 * *", zone = "Asia/Jakarta")
	@SchedulerLock(name = "depreciation-monthly")
	void run() {
		var month = YearMonth.now(AppTime.ZONE).minusMonths(1);
		if (service.calculateIfDue(month)) {
			log.info("Depreciation for {} calculated", month);
		}
		else {
			// an earlier month is still open or missing: Finance closes or calculates it, then calculates this one
			log.warn("Depreciation for {} not calculated: close the open month or calculate the missing ones first", month);
		}
	}

}
