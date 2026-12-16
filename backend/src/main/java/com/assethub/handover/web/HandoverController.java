package com.assethub.handover.web;

import com.assethub.handover.internal.HandoverService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** BAST PDFs for staff: signed as stored, or the unsigned document while it waits (FR-CHK-03). */
@Tag(name = "handovers")
@RestController
@RequestMapping("/api/v1/handovers")
class HandoverController {

	private final HandoverService handovers;

	HandoverController(HandoverService handovers) {
		this.handovers = handovers;
	}

	@GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
	@PreAuthorize("@access.can('ASSET_CHECKOUT')")
	ResponseEntity<byte[]> getHandoverPdf(@PathVariable long id) {
		var pdf = handovers.pdf(id);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.fileName()).build().toString())
			.body(pdf.content());
	}

}
