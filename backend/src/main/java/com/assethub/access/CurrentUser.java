package com.assethub.access;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The signed-in user: identity from the SSO token, permissions from the role–permission matrix. */
public record CurrentUser(
		String subject,
		String username,
		String name,
		String email,
		boolean emailVerified,
		List<String> roles,
		Map<Permission, Set<Scope>> permissions) {

	public boolean can(Permission permission) {
		return permissions.containsKey(permission);
	}

	/** Empty when the user lacks the permission. Repositories turn these into query conditions. */
	public Set<Scope> scopes(Permission permission) {
		return permissions.getOrDefault(permission, Set.of());
	}

}
