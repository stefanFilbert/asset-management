package com.assethub.access;

import java.util.List;

/** The Keycloak realm roles AssetHub knows (SRS §2.2), in display order. */
public final class Roles {

	public static final String ADMIN = "admin";

	public static final List<String> ALL = List.of(ADMIN, "it-asset-manager", "ga-asset-manager", "finance",
			"department-head", "employee", "auditor");

	private Roles() {
	}

}
