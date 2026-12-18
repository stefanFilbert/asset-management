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

	/**
	 * {@link #create} for many assets at once (imports), with the same checks but a few statements per 500 rows.
	 * Returns one outcome per input, in order: the new tag, or the same exception {@code create} would have thrown.
	 * Must run in the caller's transaction; the caller decides whether failed rows roll the rest back.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public List<CreateOutcome> createAll(List<AssetInput> inputs) {
		return service.createAll(inputs);
	}

	/** Available → in use, held by the employee and/or at the location (FR-CHK-01). 409 NOT_AVAILABLE otherwise. */
	@Transactional(propagation = Propagation.MANDATORY)
	public AssetView checkOut(String tag, Long holderId, Long locationId, AssetCondition condition) {
		return service.checkOut(tag, holderId, locationId, condition);
	}

	/** Moves the asset to an active location, keeping status and holder. Needs the edit scope (403 OUT_OF_SCOPE). */
	@Transactional(propagation = Propagation.MANDATORY)
	public AssetView relocate(String tag, long locationId) {
		return service.relocate(tag, locationId);
	}

	/** In use → available or maintenance, held by nobody (FR-CHK-06). A null location keeps the current one. */
	@Transactional(propagation = Propagation.MANDATORY)
	public AssetView checkIn(String tag, AssetStatus target, Long locationId, AssetCondition condition) {
		return service.checkIn(tag, target, locationId, condition);
	}

}
