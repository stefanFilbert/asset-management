package com.assethub.stockopname.web;

import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import com.assethub.stockopname.internal.AuditorService;
import com.assethub.stockopname.internal.ExpectedAssetView;
import com.assethub.shared.web.Problems;
import com.assethub.stockopname.internal.MyOpnameView;
import com.assethub.stockopname.internal.ScanResult;
import com.assethub.stockopname.internal.ScanService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** What an auditor needs on the phone (FR-AUD-03…06). */
@Tag(name = "opname-scan")
@RestController
class AuditorController {

	private final AuditorService service;

	private final ScanService scans;

	AuditorController(AuditorService service, ScanService scans) {
		this.service = service;
		this.scans = scans;
	}

	/** {@code photo}: base64 of a JPEG, PNG or WebP of at most about 1 MB. {@code tag} as read from the label. */
	record ScanRequest(@NotNull UUID clientUuid, @NotNull Long locationId, @NotBlank @Size(max = 64) String tag,
			@NotNull ScanResult result, @Size(max = 1000) String note, @Size(max = 1_400_000) String photo,
			@Pattern(regexp = "image/(jpeg|png|webp)") String photoType, @NotNull OffsetDateTime scannedAt) {

		ScanService.Scan toScan() {
			byte[] bytes = null;
			if (photo != null && !photo.isBlank()) {
				if (photoType == null) throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PHOTO", "A photo needs its type.");
				try {
					bytes = Base64.getDecoder().decode(photo);
				}
				catch (IllegalArgumentException e) {
					throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PHOTO", "The photo is not valid base64.");
				}
			}
			return new ScanService.Scan(clientUuid, locationId, tag, result, note, bytes, photoType, scannedAt);
		}
	}

	record ScanBatch(@NotNull @Size(min = 1, max = 50) List<@NotNull @Valid ScanRequest> scans) {
	}

	/** In-progress opnames with the locations the user may scan. */
	@GetMapping("/api/v1/me/opnames")
	@PreAuthorize("@access.can('OPNAME_SCAN')")
	List<MyOpnameView> listMyOpnames() {
		return service.mine();
	}

	/** The expected assets of one location, cached on the phone so lookups work offline. */
	@GetMapping("/api/v1/opnames/{id}/locations/{locationId}/expected")
	@PreAuthorize("@access.can('OPNAME_SCAN')")
	List<ExpectedAssetView> listExpectedAssets(@PathVariable long id, @PathVariable long locationId) {
		return service.expected(id, locationId);
	}

	/**
	 * Scans from the phone's queue (FR-AUD-04, 05). Resending a scan is safe: it is accepted again without a second
	 * row. The phone may forget every accepted scan; rejected ones will never be stored and carry a code.
	 */
	@PostMapping("/api/v1/opnames/{id}/scans")
	@PreAuthorize("@access.can('OPNAME_SCAN')")
	ScanService.Receipt submitScans(@PathVariable long id, @RequestBody @Valid ScanBatch body) {
		return scans.receive(id, body.scans().stream().map(ScanRequest::toScan).toList());
	}

}
