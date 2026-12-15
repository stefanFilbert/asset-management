package com.assethub.asset;

import java.util.List;

import com.assethub.asset.internal.AssetService;
import org.springframework.stereotype.Component;

/** Entry point for other modules. Results follow the signed-in user's scope and cost rules. */
@Component
public class AssetApi {

	private final AssetService service;

	AssetApi(AssetService service) {
		this.service = service;
	}

	/** The assets with these tags the user may see, in the order asked; unknown or hidden tags are left out. */
	public List<AssetView> findVisible(List<String> tags) {
		return service.findVisible(tags);
	}

}
