package com.assethub.access;

import com.assethub.access.internal.KeycloakRoles;
import com.assethub.access.internal.RolePermissionRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * Entry point for other modules. Also used in {@code @PreAuthorize("@access.can('AUDIT_LOG_VIEW')")};
 * the check runs on the server for every call (FR-AUTH-03).
 */
@Component("access")
public class AccessApi {

	private static final String CACHE_KEY = CurrentUser.class.getName();

	private final RolePermissionRepository rolePermissions;

	AccessApi(RolePermissionRepository rolePermissions) {
		this.rolePermissions = rolePermissions;
	}

	public CurrentUser currentUser() {
		var request = RequestContextHolder.getRequestAttributes();
		if (request != null && request.getAttribute(CACHE_KEY, RequestAttributes.SCOPE_REQUEST) instanceof CurrentUser cached) {
			return cached;
		}
		var user = load();
		if (request != null) {
			request.setAttribute(CACHE_KEY, user, RequestAttributes.SCOPE_REQUEST);
		}
		return user;
	}

	public boolean can(String permission) {
		return currentUser().can(Permission.valueOf(permission));
	}

	private CurrentUser load() {
		if (!(SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Jwt jwt)) {
			throw new IllegalStateException("No signed-in user");
		}
		var roles = KeycloakRoles.of(jwt);
		return new CurrentUser(jwt.getSubject(), jwt.getClaimAsString("preferred_username"),
				jwt.getClaimAsString("name"), jwt.getClaimAsString("email"),
				Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")), roles,
				rolePermissions.effectivePermissions(roles));
	}

}
