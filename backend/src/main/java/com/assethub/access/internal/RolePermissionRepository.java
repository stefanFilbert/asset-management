package com.assethub.access.internal;

import static com.assethub.shared.jooq.Tables.ROLE_PERMISSION;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.assethub.access.Permission;
import com.assethub.access.Scope;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
public class RolePermissionRepository {

	private final DSLContext dsl;

	RolePermissionRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	/** Union of the grants of all the user's roles. */
	public Map<Permission, Set<Scope>> effectivePermissions(Collection<String> roles) {
		Map<Permission, Set<Scope>> result = new EnumMap<>(Permission.class);
		dsl.select(ROLE_PERMISSION.PERMISSION, ROLE_PERMISSION.SCOPE)
			.from(ROLE_PERMISSION)
			.where(ROLE_PERMISSION.ROLE.in(roles))
			.forEach(r -> result.computeIfAbsent(Permission.valueOf(r.value1()), p -> EnumSet.noneOf(Scope.class))
				.add(Scope.valueOf(r.value2())));
		return result;
	}

}
