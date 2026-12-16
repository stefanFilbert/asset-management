package com.assethub.selfservice.web;

import java.util.List;

import com.assethub.selfservice.internal.MyAssetView;
import com.assethub.selfservice.internal.SelfServiceService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** "My assets" for every signed-in employee, whatever their role (FR-ESS-01). */
@Tag(name = "self-service")
@RestController
@RequestMapping("/api/v1/me/assets")
class MyAssetsController {

	private final SelfServiceService service;

	MyAssetsController(SelfServiceService service) {
		this.service = service;
	}

	@GetMapping
	List<MyAssetView> listMyAssets() {
		return service.myAssets();
	}

}
