package com.assethub.selfservice.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.ASSIGNMENT;
import static com.assethub.shared.jooq.Tables.CATEGORY;
import static com.assethub.shared.jooq.Tables.HANDOVER_DOCUMENT;

import java.util.List;

import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** Read-only joins across the assignment, asset, category and handover tables. */
@Repository
class MyAssetsRepository {

	/** More than anyone holds; keeps a mistaken bulk check-out from making one huge response. */
	static final int LIMIT = 500;

	private final DSLContext dsl;

	MyAssetsRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	/** Open check-outs to the employee, BASTs waiting for them first, then newest first. */
	List<MyAssetView> held(long employeeId) {
		var bastStatus = DSL.when(HANDOVER_DOCUMENT.STATUS.eq("SIGNED").and(HANDOVER_DOCUMENT.RECEIVER_EMPLOYEE_ID.isNull()), "RECORDED")
			.otherwise(HANDOVER_DOCUMENT.STATUS);
		return dsl.select(ASSET.TAG, ASSET.NAME, CATEGORY.NAME, ASSET.BRAND, ASSET.MODEL, ASSET.SERIAL, ASSIGNMENT.TYPE,
				ASSIGNMENT.CHECKED_OUT_AT, ASSIGNMENT.DUE_BACK, ASSIGNMENT.CONDITION_OUT, ASSIGNMENT.ACCESSORIES_OUT,
				HANDOVER_DOCUMENT.ID, HANDOVER_DOCUMENT.NUMBER, bastStatus)
			.from(ASSIGNMENT)
			.join(ASSET).on(ASSET.ID.eq(ASSIGNMENT.ASSET_ID))
			.join(CATEGORY).on(CATEGORY.ID.eq(ASSET.CATEGORY_ID))
			.join(HANDOVER_DOCUMENT).on(HANDOVER_DOCUMENT.ID.eq(ASSIGNMENT.OUT_DOCUMENT_ID))
			.where(ASSIGNMENT.EMPLOYEE_ID.eq(employeeId).and(ASSIGNMENT.CHECKED_IN_AT.isNull()))
			.orderBy(DSL.when(HANDOVER_DOCUMENT.STATUS.eq("WAITING"), 0).otherwise(1), ASSIGNMENT.CHECKED_OUT_AT.desc(), ASSIGNMENT.ID.desc())
			.limit(LIMIT)
			.fetch(r -> new MyAssetView(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(), r.value7(),
					r.value8(), r.value9(), r.value10(), r.value11(), r.value12(), r.value13(), r.value14()));
	}

}
