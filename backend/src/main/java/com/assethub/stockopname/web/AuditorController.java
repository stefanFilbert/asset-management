package com.assethub.stockopname.web;

import java.util.List;

import com.assethub.stockopname.internal.AuditorService;
import com.assethub.stockopname.internal.ExpectedAssetView;
import com.assethub.stockopname.internal.MyOpnameView;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** What an auditor needs on the phone (FR-AUD-03, 06). */
@Tag(name = "opname-scan")
@RestController
class AuditorController {

	private final AuditorService service;

	AuditorController(AuditorService service) {
		this.service = service;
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

}
