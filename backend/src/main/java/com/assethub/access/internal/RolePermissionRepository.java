package com.assethub.access.internal;

import static com.assethub.shared.jooq.Tables.ROLE_PERMISSION;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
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

	public List<Grant> grants() {
		return dsl.selectFrom(ROLE_PERMISSION)
			.orderBy(ROLE_PERMISSION.ROLE, ROLE_PERMISSION.PERMISSION, ROLE_PERMISSION.SCOPE)
			.fetch(r -> new Grant(r.getRole(), Permission.valueOf(r.getPermission()), Scope.valueOf(r.getScope())));
	}

	public List<Grant> grants(String role) {
		return grants().stream().filter(g -> g.role().equals(role)).toList();
	}

	public void replace(String role, Collection<Grant> grants) {
		dsl.deleteFrom(ROLE_PERMISSION).where(ROLE_PERMISSION.ROLE.eq(role)).execute();
		var insert = dsl.insertInto(ROLE_PERMISSION, ROLE_PERMISSION.ROLE, ROLE_PERMISSION.PERMISSION, ROLE_PERMISSION.SCOPE);
		grants.forEach(g -> insert.values(role, g.permission().name(), g.scope().name()));
		if (!grants.isEmpty()) {
			insert.execute();
		}
	}

	public record Grant(String role, Permission permission, Scope scope) {
	}

}
