package com.assethub.category.internal;

import java.util.List;
import java.util.Map;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CategoryView;
import com.assethub.category.Depreciation;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

	private final CategoryRepository repository;

	private final AccessApi access;

	private final AuditLog auditLog;

	CategoryService(CategoryRepository repository, AccessApi access, AuditLog auditLog) {
		this.repository = repository;
		this.access = access;
		this.auditLog = auditLog;
	}

	public List<CategoryView> list(boolean includeInactive) {
		return repository.findAll(includeInactive);
	}

	public CategoryDetail detail(long id) {
		var all = repository.byId();
		var category = all.get(id);
		if (category == null) {
			throw Problems.notFound("Category", id);
		}
		Depreciation depreciation = null;
		Boolean bastRequired = null;
		for (var c = category; c != null; c = c.parentId() == null ? null : all.get(c.parentId())) {
			if (depreciation == null && c.depreciation().method() != null) {
				depreciation = c.depreciation();
			}
			if (bastRequired == null) {
				bastRequired = c.bastRequired();
			}
		}
		if (depreciation == null) {
			depreciation = new Depreciation(DepreciationMethod.NONE, null, null);
		}
		return new CategoryDetail(category, depreciation, depreciation.effectiveUsefulLifeMonths(), Boolean.TRUE.equals(bastRequired));
	}

	@Transactional
	public CategoryView create(CategoryView c) {
		requireScope(Permission.CATEGORY_MANAGE, c.group());
		check(null, c, c.group());
		var created = get(repository.insert(c));
		auditLog.record(AuditAction.CREATE, "category", String.valueOf(created.id()), null, created);
		return created;
	}

	/** Group cannot change; a category is deactivated bottom-up, like locations. */
	@Transactional
	public CategoryView update(long id, CategoryView c) {
		var before = get(id);
		requireScope(Permission.CATEGORY_MANAGE, before.group());
		check(id, c, before.group());
		if (before.active() && !c.active() && repository.hasActiveChildren(id)) {
			throw Problems.of(HttpStatus.CONFLICT, "HAS_ACTIVE_CHILDREN", "Deactivate the sub-categories first.");
		}
		repository.update(id, c);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "category", String.valueOf(id), before, after);
		return after;
	}

	/** Finance changes only the depreciation defaults (FR-CAT-09). Existing assets keep theirs. */
	@Transactional
	public CategoryView updateDepreciation(long id, Depreciation d) {
		var before = get(id);
		if (!inScope(Permission.CATEGORY_DEPRECIATION_EDIT, before.group())) {
			requireScope(Permission.CATEGORY_MANAGE, before.group());
		}
		checkDepreciation(d);
		repository.updateDepreciation(id, d);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "category", String.valueOf(id), before, after);
		return after;
	}

	private void check(Long id, CategoryView c, AssetGroup group) {
		checkDepreciation(c.depreciation());
		if (c.parentId() == null) {
			return;
		}
		Map<Long, CategoryView> all = repository.byId();
		var parent = all.get(c.parentId());
		if (parent == null || !parent.active() || parent.group() != group) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PARENT", "The parent must be an active category of the same group.");
		}
		for (var p = parent; p != null; p = p.parentId() == null ? null : all.get(p.parentId())) {
			if (Long.valueOf(p.id()).equals(id)) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PARENT", "A category cannot sit under itself or its sub-categories.");
			}
		}
	}

	private static void checkDepreciation(Depreciation d) {
		if (d.problem() != null) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_DEPRECIATION", d.problem());
		}
	}

	private boolean inScope(Permission permission, AssetGroup group) {
		var scopes = access.currentUser().scopes(permission);
		return scopes.contains(Scope.ALL) || scopes.contains(Scope.valueOf(group.name()));
	}

	/** IT Asset Managers manage IT categories only, GA Asset Managers company categories only (FR-CAT-09). */
	private void requireScope(Permission permission, AssetGroup group) {
		if (!inScope(permission, group)) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE", "You cannot change " + group + " categories.");
		}
	}

	private CategoryView get(long id) {
		return repository.find(id).orElseThrow(() -> Problems.notFound("Category", id));
	}

}
