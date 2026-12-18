package com.assethub.asset.internal;

import static com.assethub.shared.jooq.Tables.ASSET;
import static com.assethub.shared.jooq.Tables.EMPLOYEE;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;

import com.assethub.asset.AssetCondition;
import com.assethub.asset.AssetCounts;
import com.assethub.asset.AssetHistoryEntry;
import com.assethub.asset.AssetInput;
import com.assethub.asset.AssetStatus;
import com.assethub.asset.AssetView;
import com.assethub.asset.CreateOutcome;
import com.assethub.asset.Currency;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.category.CategoryApi;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CustomField;
import com.assethub.category.CustomFieldType;
import com.assethub.category.DepreciationMethod;
import com.assethub.location.LocationApi;
import com.assethub.organisation.OrganisationApi;
import com.assethub.shared.crypto.Encryptor;
import com.assethub.shared.spreadsheet.Csv;
import com.assethub.shared.sql.Like;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.jooq.Condition;
import org.jooq.Field;
import org.jooq.SortField;
import org.jooq.impl.DSL;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@Service
public class AssetService {

	private static final String ENCRYPTED = "enc";

	private final AssetRepository repository;

	private final AssetAccess access;

	private final CategoryApi categories;

	private final LocationApi locations;

	private final OrganisationApi organisation;

	private final AuditLog auditLog;

	private final Encryptor encryptor;

	private final TransactionTemplate savepoint;

	AssetService(AssetRepository repository, AssetAccess access, CategoryApi categories, LocationApi locations,
			OrganisationApi organisation, AuditLog auditLog, Encryptor encryptor, PlatformTransactionManager transactions) {
		this.savepoint = new TransactionTemplate(transactions);
		this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
		this.repository = repository;
		this.access = access;
		this.categories = categories;
		this.locations = locations;
		this.organisation = organisation;
		this.auditLog = auditLog;
		this.encryptor = encryptor;
	}

	/** Sortable columns; cost is left out so the order cannot reveal hidden costs. */
	private static final Map<String, Field<?>> SORTS = Map.of("tag", ASSET.TAG, "name", ASSET.NAME, "status", ASSET.STATUS,
			"purchaseDate", ASSET.PURCHASE_DATE, "warrantyEnd", ASSET.WARRANTY_END, "updatedAt", ASSET.UPDATED_AT);

	/** Most rows one export may hold (50,000 assets is the sizing target, NFR-PER-01). */
	private static final int EXPORT_LIMIT = 50_000;

	@Transactional
	public PageResponse<AssetView> list(AssetFilter filter, String sort, int page, int size) {
		var result = repository.search(where(filter), sortField(sort), page, size);
		return new PageResponse<>(result.items().stream().map(this::forReader).toList(), page, size, result.total());
	}

	/** Counts per group for the register tabs, with every filter except the group. */
	@Transactional
	public AssetCounts counts(AssetFilter filter) {
		return repository.counts(where(filter.withoutGroup()));
	}

	/** FR-AST-08: the filtered list as CSV, with the same scope and cost rules as the screen. */
	@Transactional(readOnly = true)
	public void exportCsv(AssetFilter filter, String sort, Writer out) {
		try {
			out.write(Csv.BOM);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		Csv.writeRow(out, List.of("Tag", "Name", "Group", "Category", "Status", "Condition", "Brand", "Model", "Serial",
				"Hostname", "Location", "Department", "Holder", "Purchase date", "Purchase cost", "Currency", "Book value", "Vendor",
				"PO number", "Warranty end"));
		repository.forEach(where(filter), sortField(sort), EXPORT_LIMIT, raw -> {
			var a = forReader(raw);
			Csv.writeRow(out, Arrays.asList(a.tag(), a.name(), a.group(), a.categoryName(), a.status(), a.condition(), a.brand(),
					a.model(), a.serial(), a.hostname(), a.locationName(), a.departmentName(), a.holderName(), a.purchaseDate(),
					a.purchaseCost(), a.purchaseCurrency(), a.bookValue(), a.vendor(), a.poNumber(), a.warrantyEnd()));
		});
	}

	private Condition where(AssetFilter f) {
		var c = new ArrayList<Condition>();
		c.add(access.visible());
		if (f.q() != null && !f.q().isBlank()) {
			var q = f.q().strip();
			// Holders as a list of ids, so every condition is on the asset table and its trigram indexes combine.
			var holders = DSL.array(DSL.select(EMPLOYEE.ID).from(EMPLOYEE).where(Like.containsIgnoreCase(EMPLOYEE.NAME, q)));
			c.add(DSL.or(Like.containsIgnoreCase(ASSET.TAG, q), Like.containsIgnoreCase(ASSET.NAME, q),
					Like.containsIgnoreCase(ASSET.SERIAL, q), Like.containsIgnoreCase(ASSET.HOSTNAME, q),
					ASSET.HOLDER_EMPLOYEE_ID.eq(DSL.any(holders))));
		}
		if (f.group() != null) c.add(ASSET.ASSET_GROUP.eq(f.group().name()));
		if (f.categoryId() != null) c.add(ASSET.CATEGORY_ID.in(categories.withDescendants(f.categoryId())));
		if (f.statuses() != null && !f.statuses().isEmpty()) c.add(ASSET.STATUS.in(f.statuses().stream().map(Enum::name).toList()));
		if (f.locationId() != null) c.add(ASSET.LOCATION_ID.in(locations.withDescendants(f.locationId())));
		if (f.departmentId() != null) c.add(ASSET.DEPARTMENT_ID.eq(f.departmentId()));
		if (f.holderId() != null) c.add(ASSET.HOLDER_EMPLOYEE_ID.eq(f.holderId()));
		return DSL.and(c);
	}

	/** {@code field,asc} or {@code field,desc}. */
	private static SortField<?> sortField(String sort) {
		var parts = (sort == null || sort.isBlank() ? "tag,asc" : sort).split(",");
		var field = SORTS.get(parts[0].strip());
		if (field == null || parts.length > 2) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_SORT", "Sort by one of " + new TreeSet<>(SORTS.keySet()) + ", then asc or desc.");
		}
		return parts.length == 2 && parts[1].strip().equalsIgnoreCase("desc") ? field.desc() : field.asc();
	}

	@Transactional
	public AssetView get(String tag) {
		return forReader(find(tag));
	}

	/** Draft assets may leave required custom fields empty; everything else is checked (FR-ADD-01…05, 08). */
	@Transactional
	public AssetView create(AssetInput in, boolean draft) {
		var category = category(in.categoryId());
		var group = category.category().group();
		requireEdit(group);
		checkReferences(in, null, category);
		if (!access.canSeeCost(group)) {
			in = in.withCost(null, Currency.IDR);
		}
		in = withDepreciationDefaults(in, category);
		var stored = storedCustomFields(category, in.customFields(), draft);
		var tag = categories.nextTag(in.categoryId());
		repository.insert(tag, group, draft ? AssetStatus.DRAFT : AssetStatus.AVAILABLE, in, stored, access.user().username());
		var created = find(tag);
		auditLog.record(AuditAction.CREATE, "asset", String.valueOf(created.id()), null, withoutSecrets(created));
		return forReader(created);
	}

	/** At most this many assets go into one insert statement. */
	private static final int INSERT_CHUNK = 500;

	/**
	 * {@link #create} for many assets (imports), with the same checks per row. Categories, locations and departments
	 * are looked up once, serials checked and tags reserved together, and rows inserted and audit-logged in chunks, so
	 * 5,000 rows take a few dozen round trips instead of tens of thousands (NFR-PER-04). A row that fails gets its
	 * exception, the others are created. If the database still rejects a chunk (a serial taken meanwhile), its rows go
	 * in one by one so only the bad one fails; the tag number reserved for that row is then skipped.
	 */
	public List<CreateOutcome> createAll(List<AssetInput> inputs) {
		var outcomes = new CreateOutcome[inputs.size()];
		var categoryById = new HashMap<Long, CategoryDetail>();
		var activeLocations = new HashMap<Long, Boolean>();
		var activeDepartments = new HashMap<Long, Boolean>();
		record Ready(int index, AssetInput in, Map<String, Object> stored, AssetGroup group) {
		}
		var ready = new ArrayList<Ready>();
		for (int i = 0; i < inputs.size(); i++) {
			try {
				var given = inputs.get(i);
				var category = categoryById.get(given.categoryId());
				if (category == null) {
					category = category(given.categoryId());
					categoryById.put(given.categoryId(), category);
				}
				var group = category.category().group();
				requireEdit(group);
				checkReferences(given, null, category, id -> activeLocations.computeIfAbsent(id, locations::isActive),
						id -> activeDepartments.computeIfAbsent(id, organisation::isActiveDepartment));
				var in = withDepreciationDefaults(access.canSeeCost(group) ? given : given.withCost(null, Currency.IDR), category);
				ready.add(new Ready(i, in, storedCustomFields(category, in.customFields(), false), group));
			}
			catch (ErrorResponseException e) {
				outcomes[i] = CreateOutcome.failed(e);
			}
		}

		// Serials: taken already, or twice in this batch (the unique index compares them in lower case).
		var serials = ready.stream().map(r -> lowerSerial(r.in())).filter(Objects::nonNull).collect(Collectors.toSet());
		var inUse = serials.isEmpty() ? Map.<Long, Set<String>>of() : repository.serialsInUse(categoryById.keySet(), serials);
		var seen = new HashMap<Long, Set<String>>();
		var byCategory = new LinkedHashMap<Long, List<Ready>>();
		for (var r : ready) {
			var serial = lowerSerial(r.in());
			long categoryId = r.in().categoryId();
			if (serial != null && (inUse.getOrDefault(categoryId, Set.of()).contains(serial)
					|| !seen.computeIfAbsent(categoryId, k -> new HashSet<>()).add(serial))) {
				outcomes[r.index()] = CreateOutcome.failed(
						new DuplicateKeyException("duplicate key value violates unique constraint \"asset_serial_unique\""));
				continue;
			}
			byCategory.computeIfAbsent(categoryId, k -> new ArrayList<>()).add(r);
		}

		var rowOfTag = new HashMap<String, Integer>();
		var news = new ArrayList<AssetRepository.NewAsset>();
		byCategory.forEach((categoryId, rows) -> {
			var tags = categories.nextTags(categoryId, rows.size());
			for (int k = 0; k < rows.size(); k++) {
				var r = rows.get(k);
				news.add(new AssetRepository.NewAsset(tags.get(k), r.group(), AssetStatus.AVAILABLE, r.in(), r.stored()));
				rowOfTag.put(tags.get(k), r.index());
			}
		});
		news.sort(Comparator.comparing(a -> rowOfTag.get(a.tag())));

		var actor = access.user().username();
		var created = new ArrayList<String>();
		for (int from = 0; from < news.size(); from += INSERT_CHUNK) {
			var chunk = news.subList(from, Math.min(from + INSERT_CHUNK, news.size()));
			try {
				created.addAll(savepoint.execute(s -> repository.insertAll(chunk, actor)).keySet());
			}
			catch (DataIntegrityViolationException e) {
				for (var a : chunk) {
					try {
						created.addAll(savepoint.execute(s -> repository.insertAll(List.of(a), actor)).keySet());
					}
					catch (DataIntegrityViolationException rejected) {
						outcomes[rowOfTag.get(a.tag())] = CreateOutcome.failed(rejected);
					}
				}
			}
		}

		var changes = new ArrayList<AuditLog.Change>();
		for (int from = 0; from < created.size(); from += 1000) {
			repository.findByTags(created.subList(from, Math.min(from + 1000, created.size())), DSL.noCondition()).stream()
				.sorted(Comparator.comparingLong(AssetView::id))
				.forEach(v -> changes.add(new AuditLog.Change(String.valueOf(v.id()), null, withoutSecrets(v))));
		}
		auditLog.recordAll(AuditAction.CREATE, "asset", changes);
		created.forEach(tag -> outcomes[rowOfTag.get(tag)] = CreateOutcome.created(tag));
		return Arrays.asList(outcomes);
	}

	private static String lowerSerial(AssetInput in) {
		return in.serial() == null ? null : in.serial().toLowerCase(Locale.ROOT);
	}

	/**
	 * Encrypted custom fields left out of {@code in} keep their value, because the client never receives them.
	 * Without the cost permission the stored cost is kept, whatever was sent.
	 */
	@Transactional
	public AssetView update(String tag, long version, AssetInput in) {
		var before = find(tag);
		requireEdit(before.group());
		if (before.status() == AssetStatus.DISPOSED) {
			throw Problems.of(HttpStatus.CONFLICT, "ASSET_DISPOSED", "A disposed asset cannot be changed.");
		}
		var category = category(in.categoryId());
		if (category.category().group() != before.group()) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY", "The category must stay in the " + before.group() + " group.");
		}
		checkReferences(in, before, category);
		if (!access.canSeeCost(before.group())) {
			in = in.withCost(before.purchaseCost(), before.purchaseCurrency());
		}
		in = withDepreciationDefaults(in, category);
		var values = new LinkedHashMap<String, Object>(in.customFields());
		before.customFields().forEach((key, value) -> {
			if (isEncrypted(value) && !values.containsKey(key)) {
				values.put(key, encryptor.decrypt(String.valueOf(((Map<?, ?>) value).get(ENCRYPTED))));
			}
		});
		var stored = storedCustomFields(category, values, before.status() == AssetStatus.DRAFT);
		if (!repository.update(before.id(), version, in, stored, access.user().username())) {
			throw Problems.of(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Someone else changed this asset. Reload and try again.");
		}
		var after = find(tag);
		auditLog.record(AuditAction.UPDATE, "asset", String.valueOf(before.id()), withoutSecrets(before), withoutSecrets(after));
		return forReader(after);
	}

	/**
	 * Status set by hand (FR-AST-09). Moving into or out of "in use" belongs to check-out and check-in (which can
	 * send the asset to maintenance), so an open assignment always means "in use". Publishing a draft checks the
	 * required custom fields.
	 */
	@Transactional
	public AssetView changeStatus(String tag, AssetStatus target, String reason) {
		var before = find(tag);
		requireEdit(before.group());
		var from = before.status();
		boolean manual = target != AssetStatus.IN_USE && from != AssetStatus.IN_USE;
		if (!from.canMoveTo(target) || !manual) {
			throw Problems.of(HttpStatus.CONFLICT, "INVALID_TRANSITION", "An asset cannot go from " + from + " to " + target + " here.");
		}
		if (from == AssetStatus.DRAFT) {
			var values = new LinkedHashMap<String, Object>();
			before.customFields().forEach((key, value) -> values.put(key, isEncrypted(value) ? "set" : value));
			categories.validateCustomFields(before.categoryId(), values, false);
		}
		if (!repository.updateStatus(before.id(), from, target, access.user().username())) {
			throw Problems.of(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Someone else changed this asset. Reload and try again.");
		}
		var after = new LinkedHashMap<String, Object>();
		after.put("status", target);
		if (reason != null && !reason.isBlank()) after.put("reason", reason.strip());
		auditLog.record(AuditAction.STATUS_CHANGE, "asset", String.valueOf(before.id()), Map.of("status", from), after);
		return forReader(find(tag));
	}

	/** Check-out (FR-CHK-01): an available asset goes in use, held by an employee or placed at a location (or both). */
	@Transactional
	public AssetView checkOut(String tag, Long holderId, Long locationId, AssetCondition condition) {
		var before = find(tag);
		requireCheckOut(before);
		if (before.status() != AssetStatus.AVAILABLE) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_AVAILABLE", "Only an available asset can be checked out.");
		}
		return move(before, AssetStatus.IN_USE, holderId, locationId, condition, AuditAction.CHECK_OUT);
	}

	/** Check-in (FR-CHK-06): an asset in use comes back available or goes to maintenance, held by nobody. */
	@Transactional
	public AssetView checkIn(String tag, AssetStatus target, Long locationId, AssetCondition condition) {
		var before = find(tag);
		requireCheckOut(before);
		if (before.status() != AssetStatus.IN_USE || (target != AssetStatus.AVAILABLE && target != AssetStatus.MAINTENANCE)) {
			throw Problems.of(HttpStatus.CONFLICT, "INVALID_TRANSITION", "An asset cannot go from " + before.status() + " to " + target + " here.");
		}
		return move(before, target, null, locationId, condition, AuditAction.CHECK_IN);
	}

	/** Moves an asset to another location, keeping its status and holder (stock opname, FR-AUD-08). */
	@Transactional
	public AssetView relocate(String tag, long locationId) {
		var before = find(tag);
		requireEdit(before.group());
		return move(before, before.status(), before.holderId(), locationId, before.condition(), AuditAction.UPDATE);
	}

	/** {@code locationId} null keeps the asset where it is. */
	private AssetView move(AssetView before, AssetStatus target, Long holderId, Long locationId, AssetCondition condition,
			AuditAction action) {
		if (locationId != null && !Objects.equals(locationId, before.locationId()) && !locations.isActive(locationId)) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_LOCATION", "The location must exist and be active.");
		}
		if (!repository.moveHolder(before.id(), before.status(), target, holderId, locationId == null ? before.locationId() : locationId,
				condition, access.user().username())) {
			throw Problems.of(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Someone else changed this asset. Reload and try again.");
		}
		var after = find(before.tag());
		auditLog.record(action, "asset", String.valueOf(before.id()), place(before), place(after));
		return forReader(after);
	}

	/** What check-out and check-in change, by name, for the history timeline. */
	private static Map<String, Object> place(AssetView a) {
		var m = new LinkedHashMap<String, Object>();
		m.put("status", a.status());
		m.put("holder", a.holderName());
		m.put("location", a.locationName());
		m.put("condition", a.condition());
		return m;
	}

	private void requireCheckOut(AssetView asset) {
		if (!access.canCheckOut(asset.group())) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE", "You cannot check out " + asset.group() + " assets.");
		}
	}

	/** Newest first; cost values are removed for readers without the cost permission (FR-AST-04). */
	@Transactional
	public PageResponse<AssetHistoryEntry> history(String tag, int page, int size) {
		var asset = find(tag);
		boolean cost = access.canSeeCost(asset.group());
		var entries = auditLog.history("asset", String.valueOf(asset.id()), page, size);
		return new PageResponse<>(entries.items().stream()
			.map(e -> new AssetHistoryEntry(e.at(), e.actorName(), e.action(), cost ? e.before() : withoutCost(e.before()),
					cost ? e.after() : withoutCost(e.after())))
			.toList(), page, size, entries.total());
	}

	private static JsonNode withoutCost(JsonNode node) {
		if (node instanceof ObjectNode o) {
			o.remove("purchaseCost");
		}
		return node;
	}

	/** The assets with these tags that the user may see, in the order asked; unknown or hidden tags are left out. */
	@Transactional
	public List<AssetView> findVisible(List<String> tags) {
		var byTag = repository.findByTags(tags, access.visible()).stream()
			.collect(Collectors.toMap(AssetView::tag, this::forReader));
		return tags.stream().distinct().filter(byTag::containsKey).map(byTag::get).toList();
	}

	AssetView find(String tag) {
		return repository.findByTag(tag, access.visible()).orElseThrow(() -> Problems.notFound("Asset", tag));
	}

	/** What the current user may see: no secrets, and no cost without the permission (FR-AST-04). */
	AssetView forReader(AssetView a) {
		var v = withoutSecrets(a);
		if (access.canSeeCost(a.group())) {
			return v;
		}
		return new AssetView(v.id(), v.tag(), v.name(), v.group(), v.categoryId(), v.categoryName(), v.brand(), v.model(),
				v.serial(), v.hostname(), v.status(), v.condition(), v.locationId(), v.locationName(), v.departmentId(),
				v.departmentName(), v.holderId(), v.holderName(), null, v.purchaseCurrency(), v.purchaseDate(), v.vendor(), v.poNumber(),
				v.warrantyEnd(), v.depreciationMethod(), v.usefulLifeMonths(), null, v.customFields(), v.secretFields(), v.version(),
				v.createdAt(), v.updatedAt());
	}

	private AssetView withoutSecrets(AssetView a) {
		var visible = new LinkedHashMap<String, Object>();
		var secret = new TreeSet<String>();
		a.customFields().forEach((key, value) -> {
			if (isEncrypted(value)) secret.add(key);
			else visible.put(key, value);
		});
		return new AssetView(a.id(), a.tag(), a.name(), a.group(), a.categoryId(), a.categoryName(), a.brand(), a.model(),
				a.serial(), a.hostname(), a.status(), a.condition(), a.locationId(), a.locationName(), a.departmentId(),
				a.departmentName(), a.holderId(), a.holderName(), a.purchaseCost(), a.purchaseCurrency(), a.purchaseDate(), a.vendor(), a.poNumber(),
				a.warrantyEnd(), a.depreciationMethod(), a.usefulLifeMonths(), a.bookValue(), visible, secret.stream().toList(), a.version(),
				a.createdAt(), a.updatedAt());
	}

	private static boolean isEncrypted(Object value) {
		return value instanceof Map<?, ?> m && m.containsKey(ENCRYPTED);
	}

	/** Validated and normalised by the category module; ENCRYPTED_TEXT values are encrypted here (NFR-SEC-05). */
	private Map<String, Object> storedCustomFields(CategoryDetail category, Map<String, Object> values, boolean draft) {
		var stored = new LinkedHashMap<>(categories.validateCustomFields(category, values, draft));
		category.fields().stream()
			.filter(f -> f.type() == CustomFieldType.ENCRYPTED_TEXT)
			.map(CustomField::key)
			.filter(stored::containsKey)
			.forEach(key -> stored.put(key, Map.of(ENCRYPTED, encryptor.encrypt(String.valueOf(stored.get(key))))));
		return stored;
	}

	/** No method given: take the category's effective default (FR-ADD-05). */
	private AssetInput withDepreciationDefaults(AssetInput in, CategoryDetail category) {
		if (in.depreciationMethod() == null) {
			if (in.usefulLifeMonths() != null) {
				throw invalidDepreciation();
			}
			var d = category.effectiveDepreciation();
			return in.withDepreciation(d == null ? null : d.method(), category.effectiveUsefulLifeMonths());
		}
		if ((in.depreciationMethod() == DepreciationMethod.NONE) != (in.usefulLifeMonths() == null)) {
			throw invalidDepreciation();
		}
		return in;
	}

	private static RuntimeException invalidDepreciation() {
		return Problems.of(HttpStatus.BAD_REQUEST, "INVALID_DEPRECIATION",
				"Give a useful life with a depreciating method, none with NONE, or leave both empty for the category default.");
	}

	/** Only changed references must be active, so an old inactive location does not block other edits. */
	private void checkReferences(AssetInput in, AssetView before, CategoryDetail category) {
		checkReferences(in, before, category, locations::isActive, organisation::isActiveDepartment);
	}

	private void checkReferences(AssetInput in, AssetView before, CategoryDetail category, LongPredicate activeLocation,
			LongPredicate activeDepartment) {
		boolean newLocation = before == null || !Objects.equals(in.locationId(), before.locationId());
		if (newLocation && in.locationId() != null && !activeLocation.test(in.locationId())) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_LOCATION", "The location must exist and be active.");
		}
		boolean newDepartment = before == null || !Objects.equals(in.departmentId(), before.departmentId());
		if (newDepartment && in.departmentId() != null && !activeDepartment.test(in.departmentId())) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_DEPARTMENT", "The department must exist and be active.");
		}
		boolean newCategory = before == null || in.categoryId() != before.categoryId();
		if (newCategory && !category.category().active()) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY", "The category must be active.");
		}
	}

	private CategoryDetail category(long id) {
		try {
			return categories.detail(id);
		}
		catch (ErrorResponseException e) {
			if (e.getStatusCode().value() == 404) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY", "The category does not exist.");
			}
			throw e;
		}
	}

	private void requireEdit(com.assethub.category.AssetGroup group) {
		if (!access.canEdit(group)) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE", "You cannot change " + group + " assets.");
		}
	}

}
