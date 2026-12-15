package com.assethub.access.internal;

import java.util.List;
import java.util.Map;

import org.springframework.security.oauth2.jwt.Jwt;

/** Realm roles from a Keycloak token, as named in Keycloak (e.g. {@code it-asset-manager}). */
public final class KeycloakRoles {

	private KeycloakRoles() {
	}

	public static List<String> of(Jwt jwt) {
		Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
		if (realmAccess == null || !(realmAccess.get("roles") instanceof List<?> roles)) {
			return List.of();
		}
		return roles.stream().map(String::valueOf).toList();
	}

}
