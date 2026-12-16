package com.assethub.asset;

import java.util.List;

import com.assethub.asset.internal.AssetService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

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

	/**
	 * Creates an asset with the same checks as the web form: edit scope, active references, custom fields, a tag from
	 * the category (FR-ADD-02), and an audit-log entry. Must run in the caller's transaction, so a caller can roll a
	 * row back (the tag number with it). Errors are {@code ErrorResponseException}s with a {@code code}, or a
	 * {@code DuplicateKeyException} for a serial used twice in the category.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public AssetView create(AssetInput in, boolean draft) {
		return service.create(in, draft);
	}

}
