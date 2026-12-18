package com.assethub.asset.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.CATEGORY;
import static com.assethub.shared.jooq.Tables.DEPARTMENT;
import static com.assethub.shared.jooq.Tables.DEPRECIATION_ENTRY;
import static com.assethub.shared.jooq.Tables.EMPLOYEE;
import static com.assethub.shared.jooq.Tables.LOCATION;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetCounts;
import com.assethub.asset.AssetInput;
import com.assethub.asset.AssetStatus;
import com.assethub.asset.AssetView;
import com.assethub.asset.Currency;
import com.assethub.category.AssetGroup;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.jooq.tables.records.AssetRecord;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.InsertSetMoreStep;
import org.jooq.Field;
import org.jooq.JSONB;
import org.jooq.Record;
import org.jooq.SelectOnConditionStep;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads join {@code category}, {@code location}, {@code department} and {@code employee} read-only for names
 * (read-side exception, Module_Layout §3.4). Returned views hold custom fields as stored, secrets still encrypted.
 */
@Repository
class AssetRepository {

	private static final Field<String> CATEGORY_NAME = CATEGORY.NAME.as("category_name");

	private static final Field<String> LOCATION_NAME = LOCATION.NAME.as("location_name");

	private static final Field<String> DEPARTMENT_NAME = DEPARTMENT.NAME.as("department_name");

	private static final Field<String> HOLDER_NAME = EMPLOYEE.NAME.as("holder_name");

	/** Read-only from the depreciation module: the book value at the end of the latest calculated month. */
	private static final Field<BigDecimal> BOOK_VALUE = DSL.field(DSL.select(DEPRECIATION_ENTRY.BOOK_VALUE)
		.from(DEPRECIATION_ENTRY)
		.where(DEPRECIATION_ENTRY.ASSET_ID.eq(ASSET.ID))
		.orderBy(DEPRECIATION_ENTRY.PERIOD.desc())
		.limit(1)).as("book_value");

	private final DSLContext dsl;

	private final JsonMapper json;

	AssetRepository(DSLContext dsl, JsonMapper json) {
		this.dsl = dsl;
		this.json = json;
	}

	List<AssetView> findByTags(Collection<String> tags, Condition visible) {
		return select().where(ASSET.TAG.in(tags)).and(visible).fetch(this::toView);
	}

	Optional<AssetView> findByTag(String tag, Condition visible) {
		return select().where(ASSET.TAG.eq(tag)).and(visible).fetchOptional(this::toView);
	}

	long insert(String tag, AssetGroup group, AssetStatus status, AssetInput in, Map<String, Object> customFields, String actor) {
		var r = fields(in, customFields, actor);
		r.setTag(tag);
		r.setAssetGroup(group.name());
		r.setStatus(status.name());
		r.setCreatedBy(actor);
		return dsl.insertInto(ASSET).set(r).returning(ASSET.ID).fetchSingle(ASSET.ID);
	}

	/** A new asset for {@link #insertAll}. */
	record NewAsset(String tag, AssetGroup group, AssetStatus status, AssetInput in, Map<String, Object> customFields) {
	}

	/** Inserts the assets in one statement and returns tag → id. Fails as a whole when any row breaks a constraint. */
	Map<String, Long> insertAll(List<NewAsset> assets, String actor) {
		InsertSetMoreStep<AssetRecord> insert = null;
		for (var a : assets) {
			var r = fields(a.in(), a.customFields(), actor);
			r.setTag(a.tag());
			r.setAssetGroup(a.group().name());
			r.setStatus(a.status().name());
			r.setCreatedBy(actor);
			insert = insert == null ? dsl.insertInto(ASSET).set(r) : insert.newRecord().set(r);
		}
		return insert == null ? Map.of() : insert.returning(ASSET.ID, ASSET.TAG).fetchMap(ASSET.TAG, ASSET.ID);
	}

	/** Which of these serials (lower case) each category already uses, as the unique index compares them. */
	Map<Long, Set<String>> serialsInUse(Collection<Long> categoryIds, Collection<String> lowerSerials) {
		var lower = DSL.lower(ASSET.SERIAL);
		var used = new HashMap<Long, Set<String>>();
		var serials = List.copyOf(lowerSerials);
		for (int from = 0; from < serials.size(); from += 1000) {
			dsl.select(ASSET.CATEGORY_ID, lower).from(ASSET)
				.where(ASSET.CATEGORY_ID.in(categoryIds)).and(lower.in(serials.subList(from, Math.min(from + 1000, serials.size()))))
				.forEach(r -> used.computeIfAbsent(r.value1(), k -> new HashSet<>()).add(r.value2()));
		}
		return used;
	}

	/** False when someone else saved first (the version moved on). */
	boolean update(long id, long version, AssetInput in, Map<String, Object> customFields, String actor) {
		return dsl.update(ASSET)
			.set(fields(in, customFields, actor))
			.set(ASSET.VERSION, ASSET.VERSION.plus(1))
			.set(ASSET.UPDATED_AT, OffsetDateTime.now())
			.where(ASSET.ID.eq(id).and(ASSET.VERSION.eq(version)))
			.execute() == 1;
	}

	/** False when the status was changed meanwhile. */
	boolean updateStatus(long id, AssetStatus from, AssetStatus to, String actor) {
		return dsl.update(ASSET)
			.set(ASSET.STATUS, to.name())
			.set(ASSET.VERSION, ASSET.VERSION.plus(1))
			.set(ASSET.UPDATED_AT, OffsetDateTime.now())
			.set(ASSET.UPDATED_BY, actor)
			.where(ASSET.ID.eq(id).and(ASSET.STATUS.eq(from.name())))
			.execute() == 1;
	}

	/** Check-out and check-in; false when the status is no longer {@code from}. */
	boolean moveHolder(long id, AssetStatus from, AssetStatus to, Long holderId, Long locationId, AssetCondition condition,
			String actor) {
		return dsl.update(ASSET)
			.set(ASSET.STATUS, to.name())
			.set(ASSET.HOLDER_EMPLOYEE_ID, holderId)
			.set(ASSET.LOCATION_ID, locationId)
			.set(ASSET.CONDITION, condition.name())
			.set(ASSET.VERSION, ASSET.VERSION.plus(1))
			.set(ASSET.UPDATED_AT, OffsetDateTime.now())
			.set(ASSET.UPDATED_BY, actor)
			.where(ASSET.ID.eq(id).and(ASSET.STATUS.eq(from.name())))
			.execute() == 1;
	}

	private AssetRecord fields(AssetInput in, Map<String, Object> customFields, String actor) {
		var r = dsl.newRecord(ASSET);
		r.setName(in.name());
		r.setCategoryId(in.categoryId());
		r.setBrand(in.brand());
		r.setModel(in.model());
		r.setSerial(in.serial());
		r.setHostname(in.hostname());
		r.setCondition(in.condition().name());
		r.setLocationId(in.locationId());
		r.setDepartmentId(in.departmentId());
		r.setPurchaseCost(in.purchaseCost());
		r.setPurchaseCurrency(in.purchaseCurrency().name());
		r.setPurchaseDate(in.purchaseDate());
		r.setVendor(in.vendor());
		r.setPoNumber(in.poNumber());
		r.setWarrantyEnd(in.warrantyEnd());
		r.setDepreciationMethod(in.depreciationMethod() == null ? null : in.depreciationMethod().name());
		r.setUsefulLifeMonths(in.usefulLifeMonths());
		r.setCustomFields(JSONB.valueOf(json.writeValueAsString(customFields)));
		r.setUpdatedBy(actor);
		r.changed(ASSET.ID, false);
		return r;
	}

	/** {@code where} may use asset columns only: it is applied to the asset table without the joins. */
	PageResponse<AssetView> search(Condition where, SortField<?> sort, int page, int size) {
		long total = dsl.fetchCount(ASSET, where);
		// The page's ids first, from the asset table alone: joins and book values are then worked out for those rows
		// only, not for every row the offset skips (NFR-PER-01).
		var ids = DSL.select(ASSET.ID).from(ASSET).where(where).orderBy(sort, ASSET.ID).limit(size).offset((long) page * size);
		var items = select().where(ASSET.ID.in(ids)).orderBy(sort, ASSET.ID).fetch(this::toView);
		return new PageResponse<>(items, page, size, total);
	}

	/** {@code where} may use asset columns only, as for {@link #search}. */
	AssetCounts counts(Condition where) {
		var byGroup = dsl.select(ASSET.ASSET_GROUP, DSL.count()).from(ASSET).where(where).groupBy(ASSET.ASSET_GROUP)
			.fetchMap(ASSET.ASSET_GROUP, DSL.count());
		long it = byGroup.getOrDefault(AssetGroup.IT.name(), 0);
		long company = byGroup.getOrDefault(AssetGroup.COMPANY.name(), 0);
		return new AssetCounts(it + company, it, company);
	}

	/** Streams rows to the consumer without holding them all in memory; call inside a transaction. */
	void forEach(Condition where, SortField<?> sort, int limit, Consumer<AssetView> consumer) {
		try (var rows = select().where(where).orderBy(sort, ASSET.ID).limit(limit).fetchSize(500).fetchStream()) {
			rows.map(this::toView).forEach(consumer);
		}
	}

	SelectOnConditionStep<Record> select() {
		return dsl.select(ASSET.asterisk(), CATEGORY_NAME, LOCATION_NAME, DEPARTMENT_NAME, HOLDER_NAME, BOOK_VALUE).from(ASSET)
			.join(CATEGORY).on(CATEGORY.ID.eq(ASSET.CATEGORY_ID))
			.leftJoin(LOCATION).on(LOCATION.ID.eq(ASSET.LOCATION_ID))
			.leftJoin(DEPARTMENT).on(DEPARTMENT.ID.eq(ASSET.DEPARTMENT_ID))
			.leftJoin(EMPLOYEE).on(EMPLOYEE.ID.eq(ASSET.HOLDER_EMPLOYEE_ID));
	}

	@SuppressWarnings("unchecked")
	AssetView toView(Record r) {
		Map<String, Object> customFields = json.readerFor(Map.class)
			.with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
			.readValue(r.get(ASSET.CUSTOM_FIELDS).data());
		var method = r.get(ASSET.DEPRECIATION_METHOD);
		var bookValue = r.get(BOOK_VALUE);
		if (bookValue == null && (method == null || method.equals(DepreciationMethod.NONE.name()))) {
			bookValue = r.get(ASSET.PURCHASE_COST);
		}
		return new AssetView(r.get(ASSET.ID), r.get(ASSET.TAG), r.get(ASSET.NAME), AssetGroup.valueOf(r.get(ASSET.ASSET_GROUP)),
				r.get(ASSET.CATEGORY_ID), r.get(CATEGORY_NAME), r.get(ASSET.BRAND), r.get(ASSET.MODEL), r.get(ASSET.SERIAL),
				r.get(ASSET.HOSTNAME), AssetStatus.valueOf(r.get(ASSET.STATUS)), AssetCondition.valueOf(r.get(ASSET.CONDITION)),
				r.get(ASSET.LOCATION_ID), r.get(LOCATION_NAME), r.get(ASSET.DEPARTMENT_ID), r.get(DEPARTMENT_NAME),
				r.get(ASSET.HOLDER_EMPLOYEE_ID), r.get(HOLDER_NAME), r.get(ASSET.PURCHASE_COST),
				Currency.valueOf(r.get(ASSET.PURCHASE_CURRENCY)), r.get(ASSET.PURCHASE_DATE),
				r.get(ASSET.VENDOR), r.get(ASSET.PO_NUMBER), r.get(ASSET.WARRANTY_END),
				method == null ? null : DepreciationMethod.valueOf(method), r.get(ASSET.USEFUL_LIFE_MONTHS), bookValue,
				customFields,
				List.of(), r.get(ASSET.VERSION), r.get(ASSET.CREATED_AT), r.get(ASSET.UPDATED_AT));
	}

}
