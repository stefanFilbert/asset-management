package com.assethub.importing.internal;

import static com.assethub.shared.jooq.Tables.IMPORT_BATCH;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.asset.AssetApi;
import com.assethub.asset.AssetInput;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.CategoryApi;
import com.assethub.category.CategoryDetail;
import com.assethub.category.CustomField;
import com.assethub.location.LocationApi;
import com.assethub.organisation.OrganisationApi;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;

/**
 * Asset import and go-live migration (FR-ADD-10). Every row goes through {@link AssetApi#create}, so imported assets
 * get the same checks, tags and audit entries as ones added by hand. All rows run in one transaction, each in its own
 * savepoint: a failing row is rolled back alone, and a dry run or a rejected all-or-nothing import rolls back the lot.
 */
@Service
public class ImportService {

	private static final Logger log = LoggerFactory.getLogger(ImportService.class);

	/** NFR-PER-04 sizes the import for 5,000 rows. */
	static final int MAX_ROWS = 5_000;

	static final int MAX_ERRORS = 1_000;

	/** Where an asset error code points in the file. */
	private static final Map<String, String> COLUMN_OF = Map.of("INVALID_CATEGORY", Column.CATEGORY.key, "OUT_OF_SCOPE",
			Column.CATEGORY.key, "INVALID_LOCATION", Column.LOCATION.key, "INVALID_DEPARTMENT", Column.DEPARTMENT.key,
			"INVALID_DEPRECIATION", Column.DEPRECIATION_METHOD.key);

	private final AccessApi access;

	private final CategoryApi categories;

	private final LocationApi locations;

	private final OrganisationApi organisation;

	private final AssetApi assets;

	private final ImportBatchRepository batches;

	private final AuditLog auditLog;

	private final TransactionTemplate tx;

	ImportService(AccessApi access, CategoryApi categories, LocationApi locations, OrganisationApi organisation,
			AssetApi assets, ImportBatchRepository batches, AuditLog auditLog, PlatformTransactionManager transactions) {
		this.access = access;
		this.categories = categories;
		this.locations = locations;
		this.organisation = organisation;
		this.assets = assets;
		this.batches = batches;
		this.auditLog = auditLog;
		this.tx = new TransactionTemplate(transactions);
	}

	/** The category's template file name and .xlsx content. */
	public Map.Entry<String, byte[]> template(long categoryId) {
		var subtree = subtree(categoryId);
		var lookups = lookups(subtree);
		var bytes = ImportTemplate.write(subtree, lookups.locationPaths, organisation.activeDepartments());
		return Map.entry("import-" + subtree.getFirst().category().code() + ".xlsx", bytes);
	}

	public ImportResult run(long categoryId, ImportMode mode, boolean dryRun, String fileName, byte[] content) {
		var subtree = subtree(categoryId);
		var root = subtree.getFirst().category();
		var sheet = Sheet.read(fileName, content);
		if (sheet.rows().isEmpty()) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "The file has no rows below the header.");
		}
		if (sheet.rows().size() > MAX_ROWS) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "TOO_MANY_ROWS", "At most " + MAX_ROWS + " rows per file; split the file.");
		}
		var customKeys = ImportTemplate.customFields(subtree).stream().map(CustomField::key).collect(Collectors.toSet());
		var errors = new ArrayList<>(RowParser.checkHeader(sheet.header(), customKeys));
		var tags = new ArrayList<String>();
		int valid = 0;
		if (errors.isEmpty()) {
			var parser = new RowParser(lookups(subtree), categoryId, subtree, sheet.header());
			valid = tx.execute(status -> {
				var rows = new ArrayList<Integer>();
				var inputs = new ArrayList<AssetInput>();
				for (var row : sheet.rows()) {
					var parsed = parser.parse(row);
					if (parsed.errors().isEmpty()) {
						rows.add(row.number());
						inputs.add(parsed.input());
					}
					else {
						errors.addAll(parsed.errors());
					}
				}
				int ok = 0;
				var outcomes = assets.createAll(inputs);
				for (int i = 0; i < outcomes.size(); i++) {
					if (outcomes.get(i).error() == null) {
						tags.add(outcomes.get(i).tag());
						ok++;
					}
					else {
						errors.addAll(errorsOf(rows.get(i), outcomes.get(i).error()));
					}
				}
				errors.sort(Comparator.comparingInt(ImportRowError::row));
				if (dryRun || mode == ImportMode.ALL_OR_NOTHING && !errors.isEmpty()) {
					status.setRollbackOnly();
				}
				return ok;
			});
		}
		var result = dryRun ? ImportStatus.CHECKED : errors.isEmpty() ? ImportStatus.IMPORTED
				: mode == ImportMode.VALID_ROWS && valid > 0 ? ImportStatus.PARTIAL : ImportStatus.REJECTED;
		if (result != ImportStatus.IMPORTED && result != ImportStatus.PARTIAL) {
			tags.clear();
		}
		var name = fileName == null || fileName.isBlank() ? "upload" : fileName.strip();
		var stored = errors.subList(0, Math.min(errors.size(), MAX_ERRORS));
		int validRows = valid;
		long id = tx.execute(status -> {
			long batchId = batches.insert(name.length() > 255 ? name.substring(0, 255) : name, root.id(), root.group(), mode,
					dryRun, result, sheet.rows().size(), validRows, errors.size(), tags, access.currentUser().username());
			batches.insertErrors(batchId, stored);
			if (!dryRun) {
				var summary = new LinkedHashMap<String, Object>();
				summary.put("fileName", name);
				summary.put("status", result);
				summary.put("rows", sheet.rows().size());
				summary.put("imported", tags.size());
				auditLog.record(AuditAction.CREATE, "import_batch", String.valueOf(batchId), null, summary);
			}
			return batchId;
		});
		return get(id);
	}

	/** The errors of a row {@link AssetApi#createAll} did not create. */
	private List<ImportRowError> errorsOf(int row, RuntimeException error) {
		if (error instanceof ErrorResponseException e) {
			var body = e.getBody();
			var code = String.valueOf(body.getProperties() == null ? "INVALID" : body.getProperties().getOrDefault("code", "INVALID"));
			if (body.getProperties() != null && body.getProperties().get("errors") instanceof Map<?, ?> fields) {
				return fields.entrySet().stream()
					.map(f -> new ImportRowError(row, Column.CUSTOM + f.getKey(), String.valueOf(f.getValue()), "Invalid custom field " + f.getKey() + "."))
					.toList();
			}
			return List.of(new ImportRowError(row, COLUMN_OF.get(code), code, body.getDetail()));
		}
		if (error instanceof DuplicateKeyException e) {
			boolean serial = String.valueOf(e.getMessage()).contains("asset_serial_unique");
			return List.of(new ImportRowError(row, serial ? Column.SERIAL.key : null, serial ? "DUPLICATE_SERIAL" : "DUPLICATE",
					serial ? "This serial is already used in the category." : "A record with this value already exists."));
		}
		if (error instanceof DataIntegrityViolationException e) {
			log.warn("Import row {} rejected by the database", row, e);
			return List.of(new ImportRowError(row, null, "INVALID_VALUE", "The database rejected a value in this row."));
		}
		throw error;
	}

	@Transactional(readOnly = true)
	public PageResponse<ImportBatchView> list(int page, int size) {
		return batches.page(visible(), page, size);
	}

	@Transactional(readOnly = true)
	public ImportResult get(long id) {
		var batch = batches.find(id, visible()).orElseThrow(() -> Problems.notFound("Import", id));
		return new ImportResult(batch, batches.errors(id), batches.tags(id));
	}

	/** Imports of the asset groups the user may import. */
	private Condition visible() {
		var scopes = access.currentUser().scopes(Permission.ASSET_IMPORT);
		if (scopes.contains(Scope.ALL)) return DSL.trueCondition();
		var groups = scopes.stream().filter(s -> s == Scope.IT || s == Scope.COMPANY).map(Scope::name).toList();
		return IMPORT_BATCH.ASSET_GROUP.in(groups);
	}

	/** The category, then its sub-categories; 403 when the user may not import its group. */
	private List<CategoryDetail> subtree(long categoryId) {
		CategoryDetail root;
		try {
			root = categories.detail(categoryId);
		}
		catch (ErrorResponseException e) {
			if (e.getStatusCode().value() == 404) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY", "The category does not exist.");
			}
			throw e;
		}
		var group = root.category().group();
		var scopes = access.currentUser().scopes(Permission.ASSET_IMPORT);
		if (!scopes.contains(Scope.ALL) && !scopes.contains(Scope.valueOf(group.name()))) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE", "You cannot import " + group + " assets.");
		}
		if (!root.category().active()) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY", "The category must be active.");
		}
		var result = new ArrayList<CategoryDetail>();
		result.add(root);
		categories.withDescendants(categoryId).stream()
			.filter(id -> id != categoryId)
			.sorted()
			.map(categories::detail)
			.filter(c -> c.category().active())
			.forEach(result::add);
		return result;
	}

	private Lookups lookups(List<CategoryDetail> subtree) {
		return new Lookups(subtree.stream().map(CategoryDetail::category).toList(), locations.all(), organisation.activeDepartments());
	}

}
