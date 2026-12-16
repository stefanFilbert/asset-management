package com.assethub.importing.internal;

import static com.assethub.shared.jooq.Tables.CATEGORY;
import static com.assethub.shared.jooq.Tables.IMPORT_BATCH;
import static com.assethub.shared.jooq.Tables.IMPORT_ROW_ERROR;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import com.assethub.category.AssetGroup;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.springframework.stereotype.Repository;

/** Reads join {@code category} read-only for its name (read-side exception, Module_Layout §3.4). */
@Repository
class ImportBatchRepository {

	private final DSLContext dsl;

	ImportBatchRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	long insert(String fileName, long categoryId, AssetGroup group, ImportMode mode, boolean dryRun, ImportStatus status,
			int totalRows, int validRows, int errorCount, List<String> tags, String actor) {
		return dsl.insertInto(IMPORT_BATCH)
			.set(IMPORT_BATCH.FILE_NAME, fileName)
			.set(IMPORT_BATCH.CATEGORY_ID, categoryId)
			.set(IMPORT_BATCH.ASSET_GROUP, group.name())
			.set(IMPORT_BATCH.MODE, mode.name())
			.set(IMPORT_BATCH.DRY_RUN, dryRun)
			.set(IMPORT_BATCH.STATUS, status.name())
			.set(IMPORT_BATCH.TOTAL_ROWS, totalRows)
			.set(IMPORT_BATCH.VALID_ROWS, validRows)
			.set(IMPORT_BATCH.ERROR_COUNT, errorCount)
			.set(IMPORT_BATCH.TAGS, tags.toArray(String[]::new))
			.set(IMPORT_BATCH.CREATED_BY, actor)
			.returning(IMPORT_BATCH.ID)
			.fetchSingle(IMPORT_BATCH.ID);
	}

	void insertErrors(long batchId, List<ImportRowError> errors) {
		if (errors.isEmpty()) return;
		var insert = dsl.insertInto(IMPORT_ROW_ERROR, IMPORT_ROW_ERROR.BATCH_ID, IMPORT_ROW_ERROR.ROW_NUMBER,
				IMPORT_ROW_ERROR.COLUMN_NAME, IMPORT_ROW_ERROR.CODE, IMPORT_ROW_ERROR.DETAIL);
		for (var e : errors) {
			insert = insert.values(batchId, e.row(), e.column(), e.code(), e.detail());
		}
		insert.execute();
	}

	PageResponse<ImportBatchView> page(Condition visible, int page, int size) {
		var items = select().where(visible).orderBy(IMPORT_BATCH.ID.desc()).limit(size).offset(page * size).fetch(this::toView);
		return new PageResponse<>(items, page, size, dsl.fetchCount(IMPORT_BATCH, visible));
	}

	Optional<ImportBatchView> find(long id, Condition visible) {
		return select().where(IMPORT_BATCH.ID.eq(id)).and(visible).fetchOptional(this::toView);
	}

	List<ImportRowError> errors(long batchId) {
		return dsl.selectFrom(IMPORT_ROW_ERROR)
			.where(IMPORT_ROW_ERROR.BATCH_ID.eq(batchId))
			.orderBy(IMPORT_ROW_ERROR.ROW_NUMBER, IMPORT_ROW_ERROR.ID)
			.fetch(r -> new ImportRowError(r.getRowNumber(), r.getColumnName(), r.getCode(), r.getDetail()));
	}

	List<String> tags(long batchId) {
		return Arrays.asList(dsl.fetchValue(IMPORT_BATCH.TAGS, IMPORT_BATCH.ID.eq(batchId)));
	}

	private SelectOnConditionStep<Record> select() {
		return dsl.select(IMPORT_BATCH.fields()).select(CATEGORY.NAME)
			.from(IMPORT_BATCH)
			.join(CATEGORY).on(CATEGORY.ID.eq(IMPORT_BATCH.CATEGORY_ID));
	}

	private ImportBatchView toView(Record r) {
		return new ImportBatchView(r.get(IMPORT_BATCH.ID), r.get(IMPORT_BATCH.FILE_NAME), r.get(IMPORT_BATCH.CATEGORY_ID),
				r.get(CATEGORY.NAME), ImportMode.valueOf(r.get(IMPORT_BATCH.MODE)), r.get(IMPORT_BATCH.DRY_RUN),
				ImportStatus.valueOf(r.get(IMPORT_BATCH.STATUS)), r.get(IMPORT_BATCH.TOTAL_ROWS), r.get(IMPORT_BATCH.VALID_ROWS),
				r.get(IMPORT_BATCH.ERROR_COUNT), r.get(IMPORT_BATCH.CREATED_AT), r.get(IMPORT_BATCH.CREATED_BY));
	}

}
