package com.assethub.handover.web;

import com.assethub.handover.internal.HandoverService;
import com.assethub.handover.internal.SigningView;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
 * Signing a pending BAST in the app (FR-ESS-02), found through "My assets" instead of the emailed link. Only the
 * receiver sees the document; anyone else gets 404.
 */
@Tag(name = "signing")
@RestController
@RequestMapping("/api/v1/me/handovers/{id}")
class MyHandoverController {

	private final HandoverService handovers;

	private final SigningRateLimit rateLimit;

	MyHandoverController(HandoverService handovers, SigningRateLimit rateLimit) {
		this.handovers = handovers;
		this.rateLimit = rateLimit;
	}

	@GetMapping
	SigningView getMyHandover(@PathVariable long id) {
		rateLimit.check();
		return handovers.openMine(id);
	}

	/** The signed PDF as stored, or a preview of the unsigned document. */
	@GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	ResponseEntity<byte[]> getMyHandoverPdf(@PathVariable long id) {
		rateLimit.check();
		var pdf = handovers.pdfMine(id);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(pdf.fileName()).build().toString())
			.body(pdf.content());
	}

	@PostMapping
	SigningView signMyHandover(@PathVariable long id, @RequestBody @Valid SignController.SignRequest body, HttpServletRequest request) {
		rateLimit.check();
		return handovers.signMine(id, body.signature(), body.typedName(), request.getRemoteAddr(), SignController.userAgent(request));
	}

}
