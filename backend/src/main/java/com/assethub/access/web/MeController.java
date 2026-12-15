package com.assethub.access.web;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "me")
@RestController
@RequestMapping("/api/v1/me")
class MeController {

	private final AccessApi access;

	MeController(AccessApi access) {
		this.access = access;
	}

	/** Profile, roles and effective permissions. The UI uses this only to show or hide controls (FR-AUTH-04). */
	@GetMapping
	MeResponse getMe() {
		var u = access.currentUser();
		return new MeResponse(u.subject(), u.username(), u.name(), u.email(), u.roles(), u.permissions());
	}

	record MeResponse(String subject, String username, String name, String email, List<String> roles,
			Map<Permission, Set<Scope>> permissions) {
	}

}
