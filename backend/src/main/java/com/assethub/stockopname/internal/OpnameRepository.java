package com.assethub.stockopname.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.EMPLOYEE;
import static com.assethub.shared.jooq.Tables.OPNAME;
import static com.assethub.shared.jooq.Tables.OPNAME_AUDITOR;
import static com.assethub.shared.jooq.Tables.OPNAME_EXPECTED;
import static com.assethub.shared.jooq.Tables.OPNAME_LOCATION;
import static com.assethub.shared.jooq.Tables.OPNAME_SCAN;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.assethub.category.AssetGroup;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.QueryPart;
import org.jooq.Record;
import org.jooq.Record2;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
class OpnameRepository {

	/** The latest scan per asset (or per unregistered tag), by when it was scanned on the phone. */
	private static final String LATEST = """
			WITH latest AS (
			    SELECT DISTINCT ON (coalesce(asset_id::text, 't:' || upper(tag))) *
			    FROM opname_scan WHERE opname_id = {0}
			    ORDER BY coalesce(asset_id::text, 't:' || upper(tag)), scanned_at DESC, id DESC
			)
			""";

	private final DSLContext dsl;

	OpnameRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	record Header(long id, String name, LocalDate periodStart, LocalDate periodEnd, AssetGroup group, OpnameStatus status,
			OffsetDateTime createdAt, String createdBy, OffsetDateTime startedAt, OffsetDateTime closedAt, String closedBy,
			BigDecimal accuracy) {
	}

	record Counts(int expected, int verified, int found, int mismatches) {
	}

	long insert(String name, LocalDate start, LocalDate end, AssetGroup group, String actor) {
		return dsl.insertInto(OPNAME)
			.set(OPNAME.NAME, name)
			.set(OPNAME.PERIOD_START, start)
			.set(OPNAME.PERIOD_END, end)
			.set(OPNAME.ASSET_GROUP, group == null ? null : group.name())
			.set(OPNAME.CREATED_BY, actor)
			.returning(OPNAME.ID)
			.fetchSingle(OPNAME.ID);
	}

	/** False when it is no longer a draft. */
	boolean updateDraft(long id, String name, LocalDate start, LocalDate end, AssetGroup group) {
		return dsl.update(OPNAME)
			.set(OPNAME.NAME, name)
			.set(OPNAME.PERIOD_START, start)
			.set(OPNAME.PERIOD_END, end)
			.set(OPNAME.ASSET_GROUP, group == null ? null : group.name())
			.where(OPNAME.ID.eq(id).and(OPNAME.STATUS.eq(OpnameStatus.DRAFT.name())))
			.execute() == 1;
	}

	/** Replaces the locations and their auditors, in the order given. */
	void replaceLocations(long id, Map<Long, List<Long>> auditorsByLocation) {
		dsl.deleteFrom(OPNAME_LOCATION).where(OPNAME_LOCATION.OPNAME_ID.eq(id)).execute();
		for (var e : auditorsByLocation.entrySet()) {
			dsl.insertInto(OPNAME_LOCATION).set(OPNAME_LOCATION.OPNAME_ID, id).set(OPNAME_LOCATION.LOCATION_ID, e.getKey()).execute();
			for (long employee : e.getValue()) {
				dsl.insertInto(OPNAME_AUDITOR)
					.set(OPNAME_AUDITOR.OPNAME_ID, id)
					.set(OPNAME_AUDITOR.LOCATION_ID, e.getKey())
					.set(OPNAME_AUDITOR.EMPLOYEE_ID, employee)
					.execute();
			}
		}
	}

	boolean deleteDraft(long id) {
		return dsl.deleteFrom(OPNAME).where(OPNAME.ID.eq(id).and(OPNAME.STATUS.eq(OpnameStatus.DRAFT.name()))).execute() == 1;
	}

	/** False when it is no longer a draft. */
	boolean markStarted(long id) {
		return dsl.update(OPNAME)
			.set(OPNAME.STATUS, OpnameStatus.IN_PROGRESS.name())
			.set(OPNAME.STARTED_AT, OffsetDateTime.now())
			.where(OPNAME.ID.eq(id).and(OPNAME.STATUS.eq(OpnameStatus.DRAFT.name())))
			.execute() == 1;
	}

	/**
	 * Copies the assets now at {@code locationIds} into the expected list of {@code scopeLocationId} (FR-AUD-02).
	 * Drafts, retired and disposed assets are not expected anywhere.
	 */
	int snapshot(long id, long scopeLocationId, Collection<Long> locationIds, AssetGroup group) {
		return dsl.execute("""
				INSERT INTO opname_expected (opname_id, asset_id, scope_location_id, location_id, tag, name, serial, holder_name)
				SELECT {0}, a.id, {1}, a.location_id, a.tag, a.name, a.serial, e.name
				FROM asset a LEFT JOIN employee e ON e.id = a.holder_employee_id
				WHERE a.location_id = ANY({2}) AND a.status IN ('AVAILABLE', 'IN_USE', 'MAINTENANCE')
				  AND ({3}::varchar IS NULL OR a.asset_group = {3})
				ON CONFLICT DO NOTHING
				""", DSL.val(id), DSL.val(scopeLocationId), DSL.val(locationIds.toArray(Long[]::new)),
				DSL.val(group == null ? null : group.name()));
	}

	Optional<Header> find(long id) {
		return dsl.selectFrom(OPNAME).where(OPNAME.ID.eq(id)).fetchOptional(r -> new Header(r.getId(), r.getName(),
				r.getPeriodStart(), r.getPeriodEnd(), r.getAssetGroup() == null ? null : AssetGroup.valueOf(r.getAssetGroup()),
				OpnameStatus.valueOf(r.getStatus()), r.getCreatedAt(), r.getCreatedBy(), r.getStartedAt(), r.getClosedAt(),
				r.getClosedBy(), r.getAccuracy()));
	}

	/** Location ids, each with its auditors by name. */
	Map<Long, List<OpnameView.Auditor>> locations(long id) {
		var result = new LinkedHashMap<Long, List<OpnameView.Auditor>>();
		dsl.select(OPNAME_LOCATION.LOCATION_ID).from(OPNAME_LOCATION).where(OPNAME_LOCATION.OPNAME_ID.eq(id))
			.orderBy(OPNAME_LOCATION.LOCATION_ID)
			.forEach(r -> result.put(r.value1(), new ArrayList<>()));
		dsl.select(OPNAME_AUDITOR.LOCATION_ID, EMPLOYEE.ID, EMPLOYEE.NAME)
			.from(OPNAME_AUDITOR).join(EMPLOYEE).on(EMPLOYEE.ID.eq(OPNAME_AUDITOR.EMPLOYEE_ID))
			.where(OPNAME_AUDITOR.OPNAME_ID.eq(id))
			.orderBy(EMPLOYEE.NAME)
			.forEach(r -> result.get(r.value1()).add(new OpnameView.Auditor(r.value2(), r.value3())));
		return result;
	}

	/** In-progress opnames: the locations each has where {@code employeeId} is an auditor. */
	Map<Long, Set<Long>> auditedBy(long employeeId) {
		var result = new LinkedHashMap<Long, Set<Long>>();
		dsl.select(OPNAME_AUDITOR.OPNAME_ID, OPNAME_AUDITOR.LOCATION_ID)
			.from(OPNAME_AUDITOR).join(OPNAME).on(OPNAME.ID.eq(OPNAME_AUDITOR.OPNAME_ID))
			.where(OPNAME_AUDITOR.EMPLOYEE_ID.eq(employeeId).and(OPNAME.STATUS.eq(OpnameStatus.IN_PROGRESS.name())))
			.orderBy(OPNAME_AUDITOR.OPNAME_ID.desc())
			.forEach(r -> result.computeIfAbsent(r.value1(), k -> new HashSet<>()).add(r.value2()));
		return result;
	}

	/** In-progress opnames matching {@code where}, newest first. */
	List<Long> inProgress(Condition where) {
		return dsl.select(OPNAME.ID).from(OPNAME).where(where.and(OPNAME.STATUS.eq(OpnameStatus.IN_PROGRESS.name())))
			.orderBy(OPNAME.ID.desc()).fetch(OPNAME.ID);
	}

	boolean isAuditor(long id, long locationId, long employeeId) {
		return dsl.fetchExists(OPNAME_AUDITOR, OPNAME_AUDITOR.OPNAME_ID.eq(id).and(OPNAME_AUDITOR.LOCATION_ID.eq(locationId))
			.and(OPNAME_AUDITOR.EMPLOYEE_ID.eq(employeeId)));
	}

	/** The snapshot for one opname location, with the latest result for each asset. */
	List<ExpectedAssetView> expected(long id, long scopeLocationId, Map<Long, String> paths) {
		return dsl.resultQuery(LATEST + """
				SELECT e.tag, e.name, e.serial, e.location_id, e.holder_name, s.result
				FROM opname_expected e LEFT JOIN latest s ON s.asset_id = e.asset_id
				WHERE e.opname_id = {0} AND e.scope_location_id = {1}
				ORDER BY e.tag
				""", DSL.val(id), DSL.val(scopeLocationId))
			.fetch(r -> {
				long location = r.get(3, Long.class);
				var result = r.get(5, String.class);
				return new ExpectedAssetView(r.get(0, String.class), r.get(1, String.class), r.get(2, String.class), location,
						paths.get(location), r.get(4, String.class), result == null ? null : ScanResult.valueOf(result));
			});
	}

	record NewScan(UUID clientUuid, long opnameId, long scopeLocationId, Long assetId, String tag, ScanResult result,
			String note, byte[] photo, String photoType, OffsetDateTime scannedAt, String scannedBy) {
	}

	/** False when a scan with this client UUID was already received (FR-AUD-05). */
	/** The new scan's id, or empty when a scan with this client UUID was received before. */
	Optional<Long> insertScan(NewScan s) {
		return dsl.insertInto(OPNAME_SCAN)
			.set(OPNAME_SCAN.CLIENT_UUID, s.clientUuid())
			.set(OPNAME_SCAN.OPNAME_ID, s.opnameId())
			.set(OPNAME_SCAN.SCOPE_LOCATION_ID, s.scopeLocationId())
			.set(OPNAME_SCAN.ASSET_ID, s.assetId())
			.set(OPNAME_SCAN.TAG, s.tag())
			.set(OPNAME_SCAN.RESULT, s.result().name())
			.set(OPNAME_SCAN.NOTE, s.note())
			.set(OPNAME_SCAN.PHOTO, s.photo())
			.set(OPNAME_SCAN.PHOTO_TYPE, s.photoType())
			.set(OPNAME_SCAN.SCANNED_AT, s.scannedAt())
			.set(OPNAME_SCAN.SCANNED_BY, s.scannedBy())
			.onConflict(OPNAME_SCAN.CLIENT_UUID).doNothing()
			.returning(OPNAME_SCAN.ID)
			.fetchOptional(OPNAME_SCAN.ID);
	}

	/** The registered asset with this tag, case ignored: its id and tag as stored. */
	Optional<Record2<Long, String>> asset(String tag) {
		return dsl.select(ASSET.ID, ASSET.TAG).from(ASSET).where(ASSET.TAG.eq(tag))
			.fetchOptional()
			.or(() -> dsl.select(ASSET.ID, ASSET.TAG).from(ASSET).where(DSL.upper(ASSET.TAG).eq(tag.toUpperCase(Locale.ROOT))).fetchOptional());
	}

	boolean isExpectedAt(long id, long assetId, long scopeLocationId) {
		return dsl.fetchExists(OPNAME_EXPECTED, OPNAME_EXPECTED.OPNAME_ID.eq(id).and(OPNAME_EXPECTED.ASSET_ID.eq(assetId))
			.and(OPNAME_EXPECTED.SCOPE_LOCATION_ID.eq(scopeLocationId)));
	}

	/** Latest scans that are not FOUND (FR-AUD-08), newest first. */
	PageResponse<MismatchView> mismatches(long id, Long scopeLocationId, boolean openOnly, Map<Long, String> paths, int page,
			int size) {
		var where = """
				FROM latest s
				LEFT JOIN asset a ON a.id = s.asset_id
				LEFT JOIN opname_expected e ON e.opname_id = s.opname_id AND e.asset_id = s.asset_id
				WHERE s.result <> 'FOUND' AND ({1}::bigint IS NULL OR s.scope_location_id = {1})
				  AND (NOT {2} OR s.resolved_at IS NULL)
				""";
		var params = new QueryPart[] { DSL.val(id), DSL.val(scopeLocationId, Long.class), DSL.val(openOnly) };
		long total = dsl.resultQuery(LATEST + "SELECT count(*) " + where, params).fetchSingle(0, Long.class);
		var items = dsl.resultQuery(LATEST + """
				SELECT s.id, s.scope_location_id, s.tag, coalesce(a.name, e.name), s.result, s.note, s.photo IS NOT NULL,
				       s.scanned_at, s.scanned_by, e.location_id, e.holder_name, s.resolution, s.resolution_note,
				       s.resolved_at, s.resolved_by
				""" + where + " ORDER BY s.scanned_at DESC, s.id DESC LIMIT " + size + " OFFSET " + ((long) page * size), params)
			.fetch(r -> {
				long location = r.get(1, Long.class);
				Long expectedAt = r.get(9, Long.class);
				var resolution = r.get(11, String.class);
				return new MismatchView(r.get(0, Long.class), location, paths.get(location), r.get(2, String.class),
						r.get(3, String.class), ScanResult.valueOf(r.get(4, String.class)), r.get(5, String.class),
						Boolean.TRUE.equals(r.get(6, Boolean.class)), r.get(7, OffsetDateTime.class), r.get(8, String.class),
						expectedAt == null ? null : paths.get(expectedAt), r.get(10, String.class),
						resolution == null ? null : Resolution.valueOf(resolution), r.get(12, String.class),
						r.get(13, OffsetDateTime.class), r.get(14, String.class));
			});
		return new PageResponse<>(items, page, size, total);
	}

	record ScanRow(long id, long opnameId, Long assetId, String tag, ScanResult result, OffsetDateTime resolvedAt) {
	}

	Optional<ScanRow> scan(long opnameId, long scanId) {
		return dsl.select(OPNAME_SCAN.ID, OPNAME_SCAN.OPNAME_ID, OPNAME_SCAN.ASSET_ID, OPNAME_SCAN.TAG, OPNAME_SCAN.RESULT,
				OPNAME_SCAN.RESOLVED_AT)
			.from(OPNAME_SCAN).where(OPNAME_SCAN.ID.eq(scanId).and(OPNAME_SCAN.OPNAME_ID.eq(opnameId)))
			.fetchOptional(r -> new ScanRow(r.value1(), r.value2(), r.value3(), r.value4(), ScanResult.valueOf(r.value5()), r.value6()));
	}

	/** False when it was resolved meanwhile. */
	boolean resolve(long scanId, Resolution resolution, String note, String actor) {
		return dsl.update(OPNAME_SCAN)
			.set(OPNAME_SCAN.RESOLUTION, resolution.name())
			.set(OPNAME_SCAN.RESOLUTION_NOTE, note)
			.set(OPNAME_SCAN.RESOLVED_AT, OffsetDateTime.now())
			.set(OPNAME_SCAN.RESOLVED_BY, actor)
			.where(OPNAME_SCAN.ID.eq(scanId).and(OPNAME_SCAN.RESOLVED_AT.isNull()))
			.execute() == 1;
	}

	Optional<ScanPhoto> photo(long opnameId, long scanId) {
		return dsl.select(OPNAME_SCAN.PHOTO, OPNAME_SCAN.PHOTO_TYPE).from(OPNAME_SCAN)
			.where(OPNAME_SCAN.ID.eq(scanId).and(OPNAME_SCAN.OPNAME_ID.eq(opnameId)).and(OPNAME_SCAN.PHOTO.isNotNull()))
			.fetchOptional(r -> new ScanPhoto(r.value1(), r.value2()));
	}

	/** A line in the closing report: an expected asset not confirmed found, or a scan of something not expected there. */
	record ReportRow(long locationId, String tag, String name, String result, Resolution resolution) {
	}

	/** Everything not plainly found, by location and tag. Expected assets never scanned have result NOT_SCANNED. */
	List<ReportRow> reportRows(long id) {
		return dsl.resultQuery(LATEST + """
				, expected AS (SELECT * FROM opname_expected WHERE opname_id = {0})
				SELECT coalesce(e.scope_location_id, s.scope_location_id), coalesce(e.tag, s.tag), coalesce(e.name, a.name),
				       coalesce(s.result, 'NOT_SCANNED'), s.resolution
				FROM expected e FULL JOIN latest s ON s.asset_id = e.asset_id
				LEFT JOIN asset a ON a.id = s.asset_id
				WHERE s.result IS NULL OR s.result <> 'FOUND'
				ORDER BY 1, 2
				""", DSL.val(id))
			.fetch(r -> {
				var resolution = r.get(4, String.class);
				return new ReportRow(r.get(0, Long.class), r.get(1, String.class), r.get(2, String.class), r.get(3, String.class),
						resolution == null ? null : Resolution.valueOf(resolution));
			});
	}

	/** False when it is no longer in progress. */
	boolean close(long id, OffsetDateTime at, String actor, BigDecimal accuracy, byte[] pdf) {
		return dsl.update(OPNAME)
			.set(OPNAME.STATUS, OpnameStatus.CLOSED.name())
			.set(OPNAME.CLOSED_AT, at)
			.set(OPNAME.CLOSED_BY, actor)
			.set(OPNAME.ACCURACY, accuracy)
			.set(OPNAME.REPORT_PDF, pdf)
			.where(OPNAME.ID.eq(id).and(OPNAME.STATUS.eq(OpnameStatus.IN_PROGRESS.name())))
			.execute() == 1;
	}

	Optional<byte[]> report(long id) {
		return dsl.select(OPNAME.REPORT_PDF).from(OPNAME).where(OPNAME.ID.eq(id).and(OPNAME.REPORT_PDF.isNotNull()))
			.fetchOptional(OPNAME.REPORT_PDF);
	}

	/** Progress per opname location (FR-AUD-07). */
	Map<Long, Counts> progress(long id) {
		var result = new HashMap<Long, Counts>();
		dsl.resultQuery(LATEST + """
				SELECT l.location_id,
				    (SELECT count(*) FROM opname_expected e
				     WHERE e.opname_id = l.opname_id AND e.scope_location_id = l.location_id) AS expected,
				    (SELECT count(*) FROM opname_expected e JOIN latest s ON s.asset_id = e.asset_id
				     WHERE e.opname_id = l.opname_id AND e.scope_location_id = l.location_id AND s.result <> 'MISSING') AS verified,
				    (SELECT count(*) FROM opname_expected e JOIN latest s ON s.asset_id = e.asset_id
				     WHERE e.opname_id = l.opname_id AND e.scope_location_id = l.location_id AND s.result = 'FOUND') AS found,
				    (SELECT count(*) FROM latest s
				     WHERE s.scope_location_id = l.location_id AND s.result <> 'FOUND' AND s.resolved_at IS NULL) AS mismatches
				FROM opname_location l WHERE l.opname_id = {0}
				""", DSL.val(id))
			.forEach(r -> result.put(r.get(0, Long.class),
					new Counts(r.get(1, Integer.class), r.get(2, Integer.class), r.get(3, Integer.class), r.get(4, Integer.class))));
		return result;
	}

	PageResponse<OpnameSummary> search(Condition where, int page, int size) {
		var locationCount = DSL.selectCount().from(OPNAME_LOCATION).where(OPNAME_LOCATION.OPNAME_ID.eq(OPNAME.ID)).<Integer>asField();
		long total = dsl.fetchCount(OPNAME, where);
		var items = dsl.select(OPNAME.asterisk(), locationCount).from(OPNAME).where(where)
			.orderBy(DSL.case_(OPNAME.STATUS).when("IN_PROGRESS", 0).when("DRAFT", 1).else_(2), OPNAME.PERIOD_START.desc(), OPNAME.ID.desc())
			.limit(size).offset(page * size)
			.fetch(r -> toSummary(r, r.get(locationCount)));
		return new PageResponse<>(items, page, size, total);
	}

	static Condition groups(Collection<String> groups) {
		return OPNAME.ASSET_GROUP.in(groups);
	}

	static Condition status(OpnameStatus status) {
		return OPNAME.STATUS.eq(status.name());
	}

	static Condition text(String q) {
		return OPNAME.NAME.containsIgnoreCase(q.strip());
	}

	private static OpnameSummary toSummary(Record r, Integer locations) {
		var group = r.get(OPNAME.ASSET_GROUP);
		return new OpnameSummary(r.get(OPNAME.ID), r.get(OPNAME.NAME), r.get(OPNAME.PERIOD_START), r.get(OPNAME.PERIOD_END),
				group == null ? null : AssetGroup.valueOf(group), OpnameStatus.valueOf(r.get(OPNAME.STATUS)),
				locations == null ? 0 : locations, r.get(OPNAME.CREATED_AT), r.get(OPNAME.CLOSED_AT), r.get(OPNAME.ACCURACY));
	}

}
