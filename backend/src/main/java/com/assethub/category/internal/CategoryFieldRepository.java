package com.assethub.category.internal;

import static com.assethub.shared.jooq.Tables.CATEGORY_FIELD;

import java.util.Collection;
import java.util.List;

import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import org.jooq.DSLContext;
import org.springframework.stereotype.Repository;

@Repository
class CategoryFieldRepository {

	private final DSLContext dsl;

	CategoryFieldRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	/** Fields of the given categories, in sort order. */
	List<CustomField> findByCategories(Collection<Long> categoryIds) {
		return dsl.selectFrom(CATEGORY_FIELD)
			.where(CATEGORY_FIELD.CATEGORY_ID.in(categoryIds))
			.orderBy(CATEGORY_FIELD.SORT_ORDER, CATEGORY_FIELD.ID)
			.fetch(r -> new CustomField(r.getCategoryId(), r.getFieldKey(), r.getLabel(), CustomFieldType.valueOf(r.getType()),
					r.getRequired(), r.getOptions() == null ? null : List.of(r.getOptions()), r.getSortOrder()));
	}

	void replace(long categoryId, List<CustomField> fields) {
		dsl.deleteFrom(CATEGORY_FIELD).where(CATEGORY_FIELD.CATEGORY_ID.eq(categoryId)).execute();
		for (var f : fields) {
			dsl.insertInto(CATEGORY_FIELD)
				.set(CATEGORY_FIELD.CATEGORY_ID, categoryId)
				.set(CATEGORY_FIELD.FIELD_KEY, f.key())
				.set(CATEGORY_FIELD.LABEL, f.label())
				.set(CATEGORY_FIELD.TYPE, f.type().name())
				.set(CATEGORY_FIELD.REQUIRED, f.required())
				.set(CATEGORY_FIELD.OPTIONS, f.options() == null ? null : f.options().toArray(String[]::new))
				.set(CATEGORY_FIELD.SORT_ORDER, f.sortOrder())
				.execute();
		}
	}

}
