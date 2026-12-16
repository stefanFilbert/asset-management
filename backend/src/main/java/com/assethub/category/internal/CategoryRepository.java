package com.assethub.category.internal;

import static com.assethub.shared.jooq.Tables.CATEGORY;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.assethub.category.AssetGroup;
import com.assethub.category.CategoryView;
import com.assethub.category.Depreciation;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.jooq.tables.records.CategoryRecord;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
class CategoryRepository {

	private final DSLContext dsl;

	CategoryRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	List<CategoryView> findAll(boolean includeInactive) {
		return dsl.selectFrom(CATEGORY)
			.where(includeInactive ? CATEGORY.ACTIVE.isNotNull() : CATEGORY.ACTIVE.isTrue())
			.orderBy(CATEGORY.NAME)
			.fetch(CategoryRepository::toView);
	}

	Map<Long, CategoryView> byId() {
		return findAll(true).stream().collect(Collectors.toMap(CategoryView::id, Function.identity()));
	}

	/**
	 * The next asset tag, for example {@code AST-LPT-00042}, in one statement: moves the counter on and locks the row
	 * until commit.
	 */
	// shortcut: fixed format PREFIX-NNNNN; make it configurable when FR-SET-02 (tag format setting) is built.
	Optional<String> takeNextTag(long id) {
		return dsl.update(CATEGORY)
			.set(CATEGORY.NEXT_SEQ, CATEGORY.NEXT_SEQ.plus(1))
			.where(CATEGORY.ID.eq(id))
			.returning(CATEGORY.NEXT_SEQ, CATEGORY.TAG_PREFIX)
			.fetchOptional(r -> "%s-%05d".formatted(r.getTagPrefix(), r.getNextSeq() - 1));
	}

	Optional<CategoryView> find(long id) {
		return dsl.selectFrom(CATEGORY).where(CATEGORY.ID.eq(id)).fetchOptional(CategoryRepository::toView);
	}

	boolean hasActiveChildren(long id) {
		return dsl.fetchExists(CATEGORY, CATEGORY.PARENT_ID.eq(id).and(CATEGORY.ACTIVE.isTrue()));
	}

	long insert(CategoryView c) {
		var r = fields(c);
		r.setAssetGroup(c.group().name());
		return dsl.insertInto(CATEGORY).set(r).returning(CATEGORY.ID).fetchSingle(CATEGORY.ID);
	}

	/** Group is fixed once created. */
	void update(long id, CategoryView c) {
		var r = fields(c);
		r.setActive(c.active());
		dsl.update(CATEGORY).set(r).where(CATEGORY.ID.eq(id)).execute();
	}

	void updateDepreciation(long id, Depreciation d) {
		dsl.update(CATEGORY)
			.set(CATEGORY.DEPRECIATION_METHOD, d.method() == null ? null : d.method().name())
			.set(CATEGORY.TAX_GROUP, d.taxGroup() == null ? null : d.taxGroup().shortValue())
			.set(CATEGORY.USEFUL_LIFE_MONTHS, d.usefulLifeMonths())
			.where(CATEGORY.ID.eq(id))
			.execute();
	}

	private CategoryRecord fields(CategoryView c) {
		var r = dsl.newRecord(CATEGORY);
		r.setCode(c.code());
		r.setName(c.name());
		r.setParentId(c.parentId());
		r.setTagPrefix(c.tagPrefix());
		r.setDescription(c.description());
		r.setDepreciationMethod(c.depreciation().method() == null ? null : c.depreciation().method().name());
		r.setTaxGroup(c.depreciation().taxGroup() == null ? null : c.depreciation().taxGroup().shortValue());
		r.setUsefulLifeMonths(c.depreciation().usefulLifeMonths());
		r.setBastRequired(c.bastRequired());
		r.changed(CATEGORY.ID, false);
		r.changed(CATEGORY.NEXT_SEQ, false);
		r.changed(CATEGORY.ACTIVE, false);
		return r;
	}

	private static CategoryView toView(CategoryRecord r) {
		var depreciation = new Depreciation(
				r.getDepreciationMethod() == null ? null : DepreciationMethod.valueOf(r.getDepreciationMethod()),
				r.getTaxGroup() == null ? null : r.getTaxGroup().intValue(), r.getUsefulLifeMonths());
		return new CategoryView(r.getId(), r.getCode(), r.getName(), AssetGroup.valueOf(r.getAssetGroup()), r.getParentId(),
				r.getTagPrefix(), r.getDescription(), depreciation, r.getBastRequired(), r.getActive());
	}

}
