package com.assethub.access;

/** What a role may do. Granted per role with one or more {@link Scope}s in the role–permission matrix (FR-SET-01). */
public enum Permission {
	ASSET_VIEW,
	ASSET_EDIT,
	ASSET_COST_VIEW, // "see costs": cost and book value are removed from responses without it (FR-AST-04)
	ASSET_IMPORT,
	ASSET_CHECKOUT,
	LABEL_PRINT,
	CATEGORY_MANAGE,
	CATEGORY_DEPRECIATION_EDIT,
	DEPARTMENT_MANAGE,
	DEPARTMENT_COST_CENTRE_EDIT,
	LOCATION_MANAGE,
	OPNAME_MANAGE,
	OPNAME_SCAN,
	DEPRECIATION_VIEW,
	DEPRECIATION_MANAGE, // calculate and close months (FR-DPR-02)
	AUDIT_LOG_VIEW,
	PERMISSION_MANAGE,
	SETTINGS_MANAGE
}
