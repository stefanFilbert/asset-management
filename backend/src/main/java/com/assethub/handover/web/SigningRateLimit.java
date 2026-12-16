package com.assethub.handover.web;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.access.AccessApi;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** Signing requests per signed-in user per minute, by link or in the app together (NFR-SEC-09). */
@Component
class SigningRateLimit {

	static final int LIMIT = 30;

	private final AccessApi access;

	// shortcut: counted in memory per instance, so the limit is per instance; move to Redis or the proxy when the app scales out.
	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

	SigningRateLimit(AccessApi access) {
		this.access = access;
	}

	/** 429 TOO_MANY_REQUESTS past {@link #LIMIT} in the current minute. */
	void check() {
		long minute = System.currentTimeMillis() / Duration.ofMinutes(1).toMillis();
		var w = windows.compute(access.currentUser().subject(), (k, old) -> old == null || old.minute != minute ? new Window(minute) : old);
		if (w.count.incrementAndGet() > LIMIT) {
			throw Problems.of(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", "Too many requests. Wait a minute and try again.");
		}
		if (windows.size() > 10_000) windows.values().removeIf(x -> x.minute != minute);
	}

	private static final class Window {

		final long minute;

		final AtomicInteger count = new AtomicInteger();

		Window(long minute) {
			this.minute = minute;
		}

	}

}
