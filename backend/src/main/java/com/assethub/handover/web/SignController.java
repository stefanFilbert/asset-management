package com.assethub.handover.web;

import com.assethub.handover.internal.HandoverService;
import com.assethub.handover.internal.SigningView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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

	private final HandoverService handovers;

	private final SigningRateLimit rateLimit;

	SignController(HandoverService handovers, SigningRateLimit rateLimit) {
		this.handovers = handovers;
		this.rateLimit = rateLimit;
	}

	/** {@code signature}: the drawn signature as a PNG data URL; or {@code typedName} for people who cannot draw one. */
	record SignRequest(@Size(max = 300_000) String signature, @Size(max = 120) String typedName) {
	}

	@GetMapping
	SigningView getSigning(@PathVariable String token) {
		rateLimit.check();
		return handovers.open(token);
	}

	/** The signed PDF as stored, or a preview of the unsigned document. */
	@GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	ResponseEntity<byte[]> getSigningPdf(@PathVariable String token) {
		rateLimit.check();
		var pdf = handovers.pdfByToken(token);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(pdf.fileName()).build().toString())
			.body(pdf.content());
	}

	@PostMapping
	SigningView sign(@PathVariable String token, @RequestBody @Valid SignRequest body, HttpServletRequest request) {
		rateLimit.check();
		return handovers.sign(token, body.signature(), body.typedName(), request.getRemoteAddr(), userAgent(request));
	}

	static String userAgent(HttpServletRequest request) {
		var userAgent = request.getHeader(HttpHeaders.USER_AGENT);
		return userAgent != null && userAgent.length() > 300 ? userAgent.substring(0, 300) : userAgent;
	}

}
