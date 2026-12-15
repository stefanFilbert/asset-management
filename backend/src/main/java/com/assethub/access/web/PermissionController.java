package com.assethub.access.web;

import java.util.List;

import com.assethub.access.Permission;
import com.assethub.access.Roles;
import com.assethub.access.Scope;
import com.assethub.access.internal.PermissionMatrixService;
import com.assethub.access.internal.RolePermissionRepository.Grant;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Role–permission matrix editor (FR-SET-01). */
@Tag(name = "permissions")
@RestController
@RequestMapping("/api/v1/permissions")
@PreAuthorize("@access.can('PERMISSION_MANAGE')")
class PermissionController {

	private final PermissionMatrixService service;

	PermissionController(PermissionMatrixService service) {
		this.service = service;
	}

	@GetMapping
	PermissionMatrix getPermissionMatrix() {
		return new PermissionMatrix(Roles.ALL, List.of(Permission.values()), List.of(Scope.values()), service.grants());
	}

	@PutMapping("/{role}")
	List<Grant> replaceRoleGrants(@PathVariable String role, @RequestBody @Valid List<@Valid GrantRequest> grants) {
		return service.replace(role, grants.stream().map(g -> new Grant(role, g.permission(), g.scope())).toList());
	}

	record PermissionMatrix(List<String> roles, List<Permission> permissions, List<Scope> scopes, List<Grant> grants) {
	}

	record GrantRequest(@NotNull Permission permission, @NotNull Scope scope) {
	}

}
