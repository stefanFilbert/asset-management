package com.assethub.asset.internal;

import static com.assethub.shared.jooq.Tables.ASSET;

import java.util.ArrayList;

import com.assethub.access.AccessApi;
import com.assethub.access.CurrentUser;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.category.AssetGroup;
import com.assethub.organisation.OrganisationApi;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Component;

/** Turns the user's permission scopes into query conditions and checks (NFR-SEC-03). */
@Component
class AssetAccess {

	private final AccessApi access;

	private final OrganisationApi organisation;

	AssetAccess(AccessApi access, OrganisationApi organisation) {
		this.access = access;
		this.organisation = organisation;
	}

	CurrentUser user() {
		return access.currentUser();
	}

	/** Assets the user may see: their group, their department's, or the ones they hold. */
	Condition visible() {
		var user = user();
		var scopes = user.scopes(Permission.ASSET_VIEW);
		if (scopes.contains(Scope.ALL)) {
			return DSL.trueCondition();
		}
		var any = new ArrayList<Condition>();
		if (scopes.contains(Scope.IT)) any.add(ASSET.ASSET_GROUP.eq(AssetGroup.IT.name()));
		if (scopes.contains(Scope.COMPANY)) any.add(ASSET.ASSET_GROUP.eq(AssetGroup.COMPANY.name()));
		if (scopes.contains(Scope.OWN_DEPARTMENT) || scopes.contains(Scope.OWN)) {
			organisation.employeeOf(user).ifPresent(employee -> {
				// shortcut: own department only, not its sub-departments; widen if heads of parent departments need them.
				if (scopes.contains(Scope.OWN_DEPARTMENT) && employee.departmentId() != null) {
					any.add(ASSET.DEPARTMENT_ID.eq(employee.departmentId()));
				}
				if (scopes.contains(Scope.OWN)) any.add(ASSET.HOLDER_EMPLOYEE_ID.eq(employee.id()));
			});
		}
		return any.isEmpty() ? DSL.falseCondition() : DSL.or(any);
	}

	boolean canEdit(AssetGroup group) {
		return inScope(Permission.ASSET_EDIT, group);
	}

	boolean canCheckOut(AssetGroup group) {
		return inScope(Permission.ASSET_CHECKOUT, group);
	}

	boolean canSeeCost(AssetGroup group) {
		return inScope(Permission.ASSET_COST_VIEW, group);
	}

	private boolean inScope(Permission permission, AssetGroup group) {
		var scopes = user().scopes(permission);
		return scopes.contains(Scope.ALL) || scopes.contains(Scope.valueOf(group.name()));
	}

}
