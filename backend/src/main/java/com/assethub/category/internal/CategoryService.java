package com.assethub.category.internal;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CategoryView;
import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import com.assethub.category.Depreciation;
import com.assethub.category.DepreciationMethod;
import com.assethub.settings.SettingsApi;
import com.assethub.shared.Trees;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CategoryService {

	private final CategoryRepository repository;

	private final CategoryFieldRepository fields;

	private final AccessApi access;

	private final AuditLog auditLog;

	private final SettingsApi settings;

	CategoryService(CategoryRepository repository, CategoryFieldRepository fields, AccessApi access, AuditLog auditLog,
			SettingsApi settings) {
		this.repository = repository;
		this.fields = fields;
		this.access = access;
		this.auditLog = auditLog;
		this.settings = settings;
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
		var chain = new ArrayList<Long>();
		for (var c = category; c != null; c = c.parentId() == null ? null : all.get(c.parentId())) {
			chain.addFirst(c.id());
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
		var effectiveFields = fields.findByCategories(chain).stream()
			.sorted(java.util.Comparator.comparingInt((CustomField f) -> chain.indexOf(f.categoryId())))
			.toList(); // ancestors first; each category's own order is kept (stable sort)
		return new CategoryDetail(category, depreciation, depreciation.effectiveUsefulLifeMonths(),
				!Boolean.FALSE.equals(bastRequired), effectiveFields); // signature required unless a category turns it off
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

	public Set<Long> withDescendants(long id) {
		return Trees.withDescendants(id, repository.findAll(true), CategoryView::id, CategoryView::parentId);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public String nextTag(long id) {
		return nextTags(id, 1).getFirst();
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public List<String> nextTags(long id, int count) {
		var first = repository.takeNextTags(id, count).orElseThrow(() -> Problems.notFound("Category", id));
		return settings.formatTags(first.prefix(), first.seq(), count);
	}

	/** For {@link com.assethub.category.CategoryApi}: checks values against the category's effective fields. */
	public CustomFieldValidator.Result validateCustomFields(List<CustomField> fields, Map<String, ?> values) {
		return CustomFieldValidator.validate(fields, values);
	}

	/** Replaces the fields this category defines itself (FR-CAT-04). Keys must not clash with ancestors or descendants. */
	@Transactional
	public CategoryDetail replaceFields(long id, List<CustomField> requested) {
		var category = get(id);
		requireScope(Permission.CATEGORY_MANAGE, category.group());
		var keys = new HashSet<String>();
		for (var f : requested) {
			if (!keys.add(f.key())) {
				throw invalidField("DUPLICATE_KEY", "Key used twice: " + f.key());
			}
			boolean dropdown = f.type() == CustomFieldType.DROPDOWN;
			if (dropdown && (f.options() == null || f.options().isEmpty() || f.options().stream().anyMatch(String::isBlank)
					|| f.options().stream().distinct().count() != f.options().size())) {
				throw invalidField("INVALID_OPTIONS", "A dropdown needs distinct, non-empty options: " + f.key());
			}
			if (!dropdown && f.options() != null && !f.options().isEmpty()) {
				throw invalidField("INVALID_OPTIONS", "Only dropdowns have options: " + f.key());
			}
		}
		var related = relatives(id);
		fields.findByCategories(related).stream().map(CustomField::key).filter(keys::contains).findFirst().ifPresent(k -> {
			throw invalidField("KEY_IN_USE", "A parent or sub-category already defines key: " + k);
		});
		var before = fields.findByCategories(List.of(id));
		fields.replace(id, requested);
		auditLog.record(AuditAction.UPDATE, "category_fields", String.valueOf(id), before, requested);
		return detail(id);
	}

	/** Ancestors and descendants of a category, without itself. */
	private List<Long> relatives(long id) {
		var all = repository.byId();
		var result = new ArrayList<Long>();
		for (var p = all.get(id).parentId(); p != null; p = all.get(p).parentId()) {
			result.add(p);
		}
		for (var c : all.values()) {
			for (var p = c.parentId(); p != null; p = all.get(p).parentId()) {
				if (p == id) {
					result.add(c.id());
					break;
				}
			}
		}
		return result;
	}

	private static RuntimeException invalidField(String code, String detail) {
		return Problems.of(HttpStatus.BAD_REQUEST, code, detail);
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
