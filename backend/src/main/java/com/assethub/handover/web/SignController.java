package com.assethub.handover.web;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.assethub.access.AccessApi;
import com.assethub.handover.internal.HandoverService;
import com.assethub.handover.internal.SigningView;
import com.assethub.shared.web.Problems;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The receiver's side of a BAST (FR-CHK-04, FR-CHK-05): open the emailed link after SSO, read, sign. Any signed-in
 * employee may call these, but only the receiver gets past the token check.
 */
@Tag(name = "signing")
@RestController
@RequestMapping("/api/v1/sign/{token}")
class SignController {

	/** Requests per signed-in user per minute (NFR-SEC-09). */
	static final int LIMIT = 30;

	private final HandoverService handovers;

	private final AccessApi access;

	// shortcut: counted in memory per instance, so the limit is per instance; move to Redis or the proxy when the app scales out.
	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

	SignController(HandoverService handovers, AccessApi access) {
		this.handovers = handovers;
		this.access = access;
	}

	record SignRequest(@Size(max = 300_000) String signature, @Size(max = 120) String typedName) {
	}

	@GetMapping
	SigningView getSigning(@PathVariable String token) {
		limit();
		return handovers.open(token);
	}

	/** The signed PDF as stored, or a preview of the unsigned document. */
	@GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	ResponseEntity<byte[]> getSigningPdf(@PathVariable String token) {
		limit();
		var pdf = handovers.pdfByToken(token);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(pdf.fileName()).build().toString())
			.body(pdf.content());
	}

	/** {@code signature}: the drawn signature as a PNG data URL; or {@code typedName} for people who cannot draw one. */
	@PostMapping
	SigningView sign(@PathVariable String token, @RequestBody @Valid SignRequest body, HttpServletRequest request) {
		limit();
		var userAgent = request.getHeader(HttpHeaders.USER_AGENT);
		if (userAgent != null && userAgent.length() > 300) userAgent = userAgent.substring(0, 300);
		return handovers.sign(token, body.signature(), body.typedName(), request.getRemoteAddr(), userAgent);
	}

	private void limit() {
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
