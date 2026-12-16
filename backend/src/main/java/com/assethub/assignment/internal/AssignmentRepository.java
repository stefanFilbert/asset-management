package com.assethub.assignment.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.ASSIGNMENT;
import static com.assethub.shared.jooq.Tables.EMPLOYEE;
import static com.assethub.shared.jooq.Tables.HANDOVER_DOCUMENT;
import static com.assethub.shared.jooq.Tables.LOCATION;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Optional;

import com.assethub.asset.AssetCondition;
import com.assethub.category.AssetGroup;
import com.assethub.shared.jooq.tables.HandoverDocument;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.springframework.stereotype.Repository;

@Repository
class AssignmentRepository {

	private static final HandoverDocument OUT_DOC = HANDOVER_DOCUMENT.as("out_doc");

	private static final HandoverDocument IN_DOC = HANDOVER_DOCUMENT.as("in_doc");

	private final DSLContext dsl;

	AssignmentRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	record NewAssignment(long assetId, AssetGroup group, Long employeeId, Long locationId, AssignmentType type,
			LocalDate dueBack, AssetCondition condition, String accessories, String notes, long documentId, String actor) {
	}

	long insert(NewAssignment a) {
		return dsl.insertInto(ASSIGNMENT)
			.set(ASSIGNMENT.ASSET_ID, a.assetId())
			.set(ASSIGNMENT.ASSET_GROUP, a.group().name())
			.set(ASSIGNMENT.EMPLOYEE_ID, a.employeeId())
			.set(ASSIGNMENT.LOCATION_ID, a.locationId())
			.set(ASSIGNMENT.TYPE, a.type().name())
			.set(ASSIGNMENT.DUE_BACK, a.dueBack())
			.set(ASSIGNMENT.CONDITION_OUT, a.condition().name())
			.set(ASSIGNMENT.ACCESSORIES_OUT, a.accessories())
			.set(ASSIGNMENT.NOTES_OUT, a.notes())
			.set(ASSIGNMENT.OUT_DOCUMENT_ID, a.documentId())
			.set(ASSIGNMENT.CHECKED_OUT_BY, a.actor())
			.returning(ASSIGNMENT.ID)
			.fetchSingle(ASSIGNMENT.ID);
	}

	/** False when it was checked in meanwhile. */
	boolean checkIn(long id, AssetCondition condition, String accessories, String notes, long documentId, String actor) {
		return dsl.update(ASSIGNMENT)
			.set(ASSIGNMENT.CONDITION_IN, condition.name())
			.set(ASSIGNMENT.ACCESSORIES_IN, accessories)
			.set(ASSIGNMENT.NOTES_IN, notes)
			.set(ASSIGNMENT.IN_DOCUMENT_ID, documentId)
			.set(ASSIGNMENT.CHECKED_IN_AT, OffsetDateTime.now())
			.set(ASSIGNMENT.CHECKED_IN_BY, actor)
			.where(ASSIGNMENT.ID.eq(id).and(ASSIGNMENT.CHECKED_IN_AT.isNull()))
			.execute() == 1;
	}

	Optional<AssignmentView> find(long id) {
		return select().where(ASSIGNMENT.ID.eq(id)).fetchOptional(AssignmentRepository::toView);
	}

	PageResponse<AssignmentView> search(Condition where, boolean newestFirst, int page, int size) {
		long total = dsl.fetchCount(select().where(where));
		var items = select().where(where)
			.orderBy(newestFirst ? ASSIGNMENT.CHECKED_IN_AT.desc() : ASSIGNMENT.DUE_BACK.asc().nullsLast(), ASSIGNMENT.ID.desc())
			.limit(size).offset(page * size)
			.fetch(AssignmentRepository::toView);
		return new PageResponse<>(items, page, size, total);
	}

	static Condition tab(AssignmentTab tab, LocalDate today) {
		var open = ASSIGNMENT.CHECKED_IN_AT.isNull();
		return switch (tab) {
			case ACTIVE -> open;
			case DUE_SOON -> open.and(ASSIGNMENT.DUE_BACK.between(today, today.plusDays(7)));
			case OVERDUE -> open.and(ASSIGNMENT.DUE_BACK.lt(today));
			case WAITING_SIGNATURE -> open.and(OUT_DOC.STATUS.eq("WAITING"));
			case HISTORY -> ASSIGNMENT.CHECKED_IN_AT.isNotNull();
		};
	}

	static Condition text(String q) {
		var like = "%" + q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
		return ASSET.TAG.likeIgnoreCase(like).or(ASSET.NAME.likeIgnoreCase(like)).or(EMPLOYEE.NAME.likeIgnoreCase(like))
			.or(LOCATION.NAME.likeIgnoreCase(like));
	}

	static Condition assetTag(String tag) {
		return ASSET.TAG.eq(tag);
	}

	static Condition groups(Collection<String> groups) {
		return ASSIGNMENT.ASSET_GROUP.in(groups);
	}

	private SelectOnConditionStep<Record> select() {
		return dsl.select(ASSIGNMENT.fields())
			.select(ASSET.TAG, ASSET.NAME, EMPLOYEE.NAME, LOCATION.NAME, OUT_DOC.NUMBER, OUT_DOC.STATUS, IN_DOC.NUMBER)
			.from(ASSIGNMENT)
			.join(ASSET).on(ASSET.ID.eq(ASSIGNMENT.ASSET_ID))
			.leftJoin(EMPLOYEE).on(EMPLOYEE.ID.eq(ASSIGNMENT.EMPLOYEE_ID))
			.leftJoin(LOCATION).on(LOCATION.ID.eq(ASSIGNMENT.LOCATION_ID))
			.join(OUT_DOC).on(OUT_DOC.ID.eq(ASSIGNMENT.OUT_DOCUMENT_ID))
			.leftJoin(IN_DOC).on(IN_DOC.ID.eq(ASSIGNMENT.IN_DOCUMENT_ID));
	}

	private static AssignmentView toView(Record r) {
		var conditionIn = r.get(ASSIGNMENT.CONDITION_IN);
		return new AssignmentView(r.get(ASSIGNMENT.ID), r.get(ASSET.TAG), r.get(ASSET.NAME), AssetGroup.valueOf(r.get(ASSIGNMENT.ASSET_GROUP)),
				r.get(ASSIGNMENT.EMPLOYEE_ID), r.get(EMPLOYEE.NAME), r.get(ASSIGNMENT.LOCATION_ID), r.get(LOCATION.NAME),
				AssignmentType.valueOf(r.get(ASSIGNMENT.TYPE)), r.get(ASSIGNMENT.DUE_BACK), AssetCondition.valueOf(r.get(ASSIGNMENT.CONDITION_OUT)),
				r.get(ASSIGNMENT.ACCESSORIES_OUT), r.get(ASSIGNMENT.NOTES_OUT), r.get(ASSIGNMENT.CHECKED_OUT_AT), r.get(ASSIGNMENT.CHECKED_OUT_BY),
				r.get(ASSIGNMENT.OUT_DOCUMENT_ID), r.get(OUT_DOC.NUMBER), r.get(OUT_DOC.STATUS),
				conditionIn == null ? null : AssetCondition.valueOf(conditionIn), r.get(ASSIGNMENT.ACCESSORIES_IN), r.get(ASSIGNMENT.NOTES_IN),
				r.get(ASSIGNMENT.CHECKED_IN_AT), r.get(ASSIGNMENT.CHECKED_IN_BY), r.get(ASSIGNMENT.IN_DOCUMENT_ID), r.get(IN_DOC.NUMBER));
	}

}
