package com.assethub.depreciation.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.CATEGORY;
import static com.assethub.shared.jooq.Tables.DEPRECIATION_ENTRY;
import static com.assethub.shared.jooq.Tables.DEPRECIATION_PERIOD;
import static org.jooq.impl.DSL.lateral;
import static org.jooq.impl.DSL.select;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import com.assethub.category.AssetGroup;
import com.assethub.category.DepreciationMethod;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

/** Owns {@code depreciation_period} and {@code depreciation_entry}; reads {@code asset} and {@code category}. */
@Repository
class DepreciationRepository {

	private static final int INSERT_CHUNK = 1_000;

	private final DSLContext dsl;

	private final JsonMapper json;

	DepreciationRepository(DSLContext dsl, JsonMapper json) {
		this.dsl = dsl;
		this.json = json;
	}

	record Period(LocalDate period, boolean closed) {
	}

	/** One asset to calculate, with what is stored for it before the month. */
	record Input(long assetId, AssetGroup group, String currency, DepreciationCalculator.Basis basis, LocalDate lastPeriod,
			BigDecimal lastAccumulated, BigDecimal decemberAccumulated) {
	}

	record Entry(long assetId, AssetGroup group, String currency, BigDecimal cost, DepreciationCalculator.Line line) {
	}

	/** Stored with the month, so reading totals never adds up every entry again. */
	record GroupTotal(AssetGroup group, String currency, int assets, BigDecimal cost, BigDecimal amount,
			BigDecimal accumulated, BigDecimal bookValue) {
	}

	/** Serialises calculating and closing until the transaction ends. */
	void lock() {
		dsl.select(DSL.field("pg_advisory_xact_lock(hashtext('depreciation'))")).fetch();
	}

	Optional<Period> latest() {
		return dsl.select(DEPRECIATION_PERIOD.PERIOD, DEPRECIATION_PERIOD.CLOSED_AT.isNotNull())
			.from(DEPRECIATION_PERIOD)
			.orderBy(DEPRECIATION_PERIOD.PERIOD.desc())
			.limit(1)
			.fetchOptional(r -> new Period(r.value1(), r.value2()));
	}

	Optional<Period> find(LocalDate period) {
		return dsl.select(DEPRECIATION_PERIOD.PERIOD, DEPRECIATION_PERIOD.CLOSED_AT.isNotNull())
			.from(DEPRECIATION_PERIOD)
			.where(DEPRECIATION_PERIOD.PERIOD.eq(period))
			.fetchOptional(r -> new Period(r.value1(), r.value2()));
	}

	/**
	 * Assets that may depreciate in {@code month}: on the books (not draft or disposed), with a cost, a purchase date
	 * up to the month's end, and a depreciating method.
	 */
	List<Input> inputs(YearMonth month) {
		var first = month.atDay(1);
		var last = DEPRECIATION_ENTRY.as("last");
		var december = DEPRECIATION_ENTRY.as("december");
		var lastEntry = lateral(select(last.PERIOD, last.ACCUMULATED)
			.from(last)
			.where(last.ASSET_ID.eq(ASSET.ID).and(last.PERIOD.lt(first)))
			.orderBy(last.PERIOD.desc())
			.limit(1)).as("l");
		return dsl.select(ASSET.ID, ASSET.ASSET_GROUP, ASSET.PURCHASE_CURRENCY, ASSET.PURCHASE_COST, ASSET.PURCHASE_DATE, ASSET.DEPRECIATION_METHOD,
					ASSET.USEFUL_LIFE_MONTHS, lastEntry.field(last.PERIOD), lastEntry.field(last.ACCUMULATED), december.ACCUMULATED)
			.from(ASSET)
			.leftJoin(lastEntry).on(DSL.trueCondition())
			.leftJoin(december).on(december.ASSET_ID.eq(ASSET.ID).and(december.PERIOD.eq(LocalDate.of(month.getYear() - 1, 12, 1))))
			.where(ASSET.STATUS.notIn("DRAFT", "DISPOSED"))
			.and(ASSET.DEPRECIATION_METHOD.in(DepreciationMethod.STRAIGHT_LINE.name(), DepreciationMethod.DECLINING_BALANCE.name()))
			.and(ASSET.PURCHASE_COST.gt(BigDecimal.ZERO))
			.and(ASSET.PURCHASE_DATE.le(month.atEndOfMonth()))
			.and(ASSET.USEFUL_LIFE_MONTHS.isNotNull())
			.orderBy(ASSET.ID)
			.fetch(r -> new Input(r.value1(), AssetGroup.valueOf(r.value2()), r.value3(),
					new DepreciationCalculator.Basis(r.value4(), r.value5(), DepreciationMethod.valueOf(r.value6()), r.value7()),
					r.value8(), r.value9(), r.value10()));
	}

	/** Replaces the month's entries; the database refuses when the month is closed. */
	void store(YearMonth month, List<Entry> entries, List<GroupTotal> totals, OffsetDateTime at, String by) {
		var period = month.atDay(1);
		var totalsJson = JSONB.valueOf(json.writeValueAsString(totals));
		dsl.insertInto(DEPRECIATION_PERIOD)
			.set(DEPRECIATION_PERIOD.PERIOD, period)
			.set(DEPRECIATION_PERIOD.CALCULATED_AT, at)
			.set(DEPRECIATION_PERIOD.CALCULATED_BY, by)
			.set(DEPRECIATION_PERIOD.TOTALS, totalsJson)
			.onConflict(DEPRECIATION_PERIOD.PERIOD)
			.doUpdate()
			.set(DEPRECIATION_PERIOD.CALCULATED_AT, at)
			.set(DEPRECIATION_PERIOD.CALCULATED_BY, by)
			.set(DEPRECIATION_PERIOD.TOTALS, totalsJson)
			.execute();
		dsl.deleteFrom(DEPRECIATION_ENTRY).where(DEPRECIATION_ENTRY.PERIOD.eq(period)).execute();
		for (int i = 0; i < entries.size(); i += INSERT_CHUNK) {
			var insert = dsl.insertInto(DEPRECIATION_ENTRY, DEPRECIATION_ENTRY.ASSET_ID, DEPRECIATION_ENTRY.PERIOD,
					DEPRECIATION_ENTRY.CURRENCY, DEPRECIATION_ENTRY.COST, DEPRECIATION_ENTRY.AMOUNT, DEPRECIATION_ENTRY.ACCUMULATED,
					DEPRECIATION_ENTRY.BOOK_VALUE);
			for (var e : entries.subList(i, Math.min(i + INSERT_CHUNK, entries.size()))) {
				insert = insert.values(e.assetId(), period, e.currency(), e.cost(), e.line().amount(), e.line().accumulated(),
						e.line().bookValue());
			}
			insert.execute();
		}
	}

	boolean close(LocalDate period, OffsetDateTime at, String by) {
		return dsl.update(DEPRECIATION_PERIOD)
			.set(DEPRECIATION_PERIOD.CLOSED_AT, at)
			.set(DEPRECIATION_PERIOD.CLOSED_BY, by)
			.where(DEPRECIATION_PERIOD.PERIOD.eq(period).and(DEPRECIATION_PERIOD.CLOSED_AT.isNull()))
			.execute() == 1;
	}

	/** Newest first, with totals per currency over the asset groups in {@code groups}. */
	List<PeriodView> periods(Set<AssetGroup> groups) {
		var result = new ArrayList<PeriodView>();
		for (var p : dsl.selectFrom(DEPRECIATION_PERIOD).orderBy(DEPRECIATION_PERIOD.PERIOD.desc()).fetch()) {
			var byCurrency = new TreeMap<String, PeriodView.Total>(); // IDR before USD
			int assets = 0;
			for (var t : json.readValue(p.getTotals().data(), GroupTotal[].class)) {
				if (!groups.contains(t.group())) continue;
				assets += t.assets();
				byCurrency.merge(t.currency(), new PeriodView.Total(t.currency(), t.cost(), t.amount(), t.accumulated(), t.bookValue()),
						(a, b) -> new PeriodView.Total(a.currency(), a.cost().add(b.cost()), a.amount().add(b.amount()),
								a.accumulated().add(b.accumulated()), a.bookValue().add(b.bookValue())));
			}
			result.add(new PeriodView(YearMonth.from(p.getPeriod()).toString(), p.getCalculatedAt(), p.getCalculatedBy(),
					p.getClosedAt(), p.getClosedBy(), assets, List.copyOf(byCurrency.values())));
		}
		return result;
	}

	PageResponse<EntryView> entries(LocalDate period, Condition assets, int page, int size) {
		var where = DEPRECIATION_ENTRY.PERIOD.eq(period).and(assets);
		long total = dsl.fetchCount(DSL.selectOne().from(DEPRECIATION_ENTRY).join(ASSET).on(ASSET.ID.eq(DEPRECIATION_ENTRY.ASSET_ID))
			.where(where));
		var items = dsl.select(ASSET.TAG, ASSET.NAME, ASSET.ASSET_GROUP, CATEGORY.NAME, DEPRECIATION_ENTRY.CURRENCY,
					DEPRECIATION_ENTRY.COST, DEPRECIATION_ENTRY.AMOUNT, DEPRECIATION_ENTRY.ACCUMULATED, DEPRECIATION_ENTRY.BOOK_VALUE)
			.from(DEPRECIATION_ENTRY)
			.join(ASSET).on(ASSET.ID.eq(DEPRECIATION_ENTRY.ASSET_ID))
			.join(CATEGORY).on(CATEGORY.ID.eq(ASSET.CATEGORY_ID))
			.where(where)
			.orderBy(ASSET.TAG)
			.limit(size)
			.offset((long) page * size)
			.fetch(r -> new EntryView(r.value1(), r.value2(), AssetGroup.valueOf(r.value3()), r.value4(), r.value5(), r.value6(),
					r.value7(), r.value8(), r.value9()));
		return new PageResponse<>(items, page, size, total);
	}

	/** The asset's entries, newest first. */
	List<AssetDepreciationView.Entry> assetEntries(long assetId) {
		return dsl.select(DEPRECIATION_ENTRY.PERIOD, DEPRECIATION_ENTRY.AMOUNT, DEPRECIATION_ENTRY.ACCUMULATED,
					DEPRECIATION_ENTRY.BOOK_VALUE, DEPRECIATION_PERIOD.CLOSED_AT.isNotNull())
			.from(DEPRECIATION_ENTRY)
			.join(DEPRECIATION_PERIOD).on(DEPRECIATION_PERIOD.PERIOD.eq(DEPRECIATION_ENTRY.PERIOD))
			.where(DEPRECIATION_ENTRY.ASSET_ID.eq(assetId))
			.orderBy(DEPRECIATION_ENTRY.PERIOD.desc())
			.fetch(r -> new AssetDepreciationView.Entry(YearMonth.from(r.value1()).toString(), r.value2(), r.value3(), r.value4(),
					r.value5()));
	}

	static Condition text(String q) {
		var like = "%" + q.strip().toLowerCase() + "%";
		return DSL.lower(ASSET.TAG).like(like).or(DSL.lower(ASSET.NAME).like(like));
	}

	static Condition groups(Collection<AssetGroup> groups) {
		return groups.isEmpty() ? DSL.falseCondition() : ASSET.ASSET_GROUP.in(groups.stream().map(AssetGroup::name).toList());
	}

	static Condition group(AssetGroup group) {
		return ASSET.ASSET_GROUP.eq(group.name());
	}

}
