package com.assethub.access;

/** How far a permission reaches (FR-SET-01). Not ordered: a user may hold several, e.g. IT and OWN. */
public enum Scope {
	ALL,
	IT,
	COMPANY,
	OWN_DEPARTMENT,
	OWN
}
