package com.assethub.access.internal;

import java.util.LinkedHashSet;
import java.util.List;

import com.assethub.access.Permission;
import com.assethub.access.Roles;
import com.assethub.access.Scope;
import com.assethub.access.internal.RolePermissionRepository.Grant;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PermissionMatrixService {

	private final RolePermissionRepository repository;

	private final AuditLog auditLog;

	PermissionMatrixService(RolePermissionRepository repository, AuditLog auditLog) {
		this.repository = repository;
		this.auditLog = auditLog;
	}

	public List<Grant> grants() {
		return repository.grants();
	}

	/** Replaces all grants of one role (FR-SET-01); the change is audit-logged (FR-LOG-01). */
	@Transactional
	public List<Grant> replace(String role, List<Grant> requested) {
		if (!Roles.ALL.contains(role)) {
			throw Problems.of(HttpStatus.NOT_FOUND, "UNKNOWN_ROLE", "Unknown role: " + role);
		}
		var grants = List.copyOf(new LinkedHashSet<>(requested.stream()
			.map(g -> new Grant(role, g.permission(), g.scope()))
			.toList()));
		if (role.equals(Roles.ADMIN) && !grants.contains(new Grant(role, Permission.PERMISSION_MANAGE, Scope.ALL))) {
			throw Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, "ADMIN_LOCKOUT",
					"Admin must keep PERMISSION_MANAGE with scope ALL, or nobody could change permissions again.");
		}
		var before = repository.grants(role);
		repository.replace(role, grants);
		auditLog.record(AuditAction.PERMISSION_CHANGE, "role", role, before, grants);
		return grants;
	}

}
