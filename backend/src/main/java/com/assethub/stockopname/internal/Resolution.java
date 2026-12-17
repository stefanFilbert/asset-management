package com.assethub.stockopname.internal;

/** How a mismatch was followed up (FR-AUD-08). Only UPDATE_LOCATION changes the asset; the others record the step. */
public enum Resolution {
	CONTACT_HOLDER,
	UPDATE_LOCATION,
	OPEN_WORK_ORDER,
	REGISTER_ASSET,
	REVIEW
}
