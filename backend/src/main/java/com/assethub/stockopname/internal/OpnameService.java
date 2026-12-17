package com.assethub.stockopname.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import com.assethub.access.AccessApi;
import com.assethub.access.Permission;
import com.assethub.access.Scope;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.category.AssetGroup;
import com.assethub.location.LocationApi;
import com.assethub.location.LocationView;
import com.assethub.organisation.EmployeeStatus;
import com.assethub.organisation.OrganisationApi;
import com.assethub.settings.SettingsApi;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.jooq.Condition;
import org.jooq.impl.DSL;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Setting up and following a stock opname (FR-AUD-01, 02, 07). Managed within the {@code OPNAME_MANAGE} scope: an
 * opname for one group needs that group's scope, one for both groups needs ALL.
 */
@Service
public class OpnameService {

	private final OpnameRepository repository;

	private final LocationApi locations;

	private final OrganisationApi organisation;

	private final AccessApi access;

	private final AuditLog auditLog;

	private final SettingsApi settings;

	OpnameService(OpnameRepository repository, LocationApi locations, OrganisationApi organisation, AccessApi access,
			AuditLog auditLog, SettingsApi settings) {
		this.repository = repository;
		this.settings = settings;
		this.locations = locations;
		this.organisation = organisation;
		this.access = access;
		this.auditLog = auditLog;
	}

	/** {@code group} null: both groups. Each location lists its auditors (employee ids). */
	public record Input(String name, LocalDate periodStart, LocalDate periodEnd, AssetGroup group, List<LocationInput> locations) {
	}

	public record LocationInput(long locationId, List<Long> auditorIds) {
	}

	@Transactional
	public OpnameView create(Input in) {
		requireManage(in.group());
		var auditors = validate(in);
		long id = repository.insert(in.name().strip(), in.periodStart(), in.periodEnd(), in.group(), access.currentUser().username());
		repository.replaceLocations(id, auditors);
		var view = view(id);
		auditLog.record(AuditAction.CREATE, "opname", String.valueOf(id), null, view);
		return view;
	}

	@Transactional
	public OpnameView update(long id, Input in) {
		var before = draft(id);
		requireManage(in.group());
		var auditors = validate(in);
		if (!repository.updateDraft(id, in.name().strip(), in.periodStart(), in.periodEnd(), in.group())) throw notDraft();
		repository.replaceLocations(id, auditors);
		var after = view(id);
		auditLog.record(AuditAction.UPDATE, "opname", String.valueOf(id), before, after);
		return after;
	}

	@Transactional
	public void delete(long id) {
		var before = draft(id);
		if (!repository.deleteDraft(id)) throw notDraft();
		auditLog.record(AuditAction.DELETE, "opname", String.valueOf(id), before, null);
	}

	/** Takes the expected snapshot per location (FR-AUD-02). Every location needs an auditor. */
	@Transactional
	public OpnameView start(long id) {
		var before = draft(id);
		if (before.locations().isEmpty()) {
			throw Problems.of(HttpStatus.CONFLICT, "NO_LOCATIONS", "Add at least one location before starting.");
		}
		if (before.locations().stream().anyMatch(l -> l.auditors().isEmpty())) {
			throw Problems.of(HttpStatus.CONFLICT, "NO_AUDITOR", "Every location needs at least one auditor.");
		}
		if (!repository.markStarted(id)) throw notDraft();
		for (var l : before.locations()) {
			repository.snapshot(id, l.locationId(), locations.withDescendants(l.locationId()), before.group());
		}
		var after = view(id);
		auditLog.record(AuditAction.STATUS_CHANGE, "opname", String.valueOf(id), before, after);
		return after;
	}

	/** Fixes the accuracy and stores the PDF report (FR-AUD-09). Scans still on phones are refused from now on. */
	@Transactional
	public OpnameView close(long id) {
		var before = detail(id);
		if (before.status() != OpnameStatus.IN_PROGRESS) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_IN_PROGRESS", "Only an opname in progress can be closed.");
		}
		int expected = before.locations().stream().mapToInt(OpnameView.LocationProgress::expected).sum();
		int found = before.locations().stream().mapToInt(OpnameView.LocationProgress::found).sum();
		var accuracy = expected == 0 ? null : percent(found, expected);
		var user = access.currentUser();
		var now = OffsetDateTime.now();
		var pdf = OpnameReportPdf.render(settings.letterhead(), before, now, user.name() == null || user.name().isBlank() ? user.username() : user.name(),
				accuracy, repository.reportRows(id));
		if (!repository.close(id, now, user.username(), accuracy, pdf)) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_IN_PROGRESS", "Only an opname in progress can be closed.");
		}
		var after = view(id);
		auditLog.record(AuditAction.STATUS_CHANGE, "opname", String.valueOf(id), before, after);
		return after;
	}

	/** The closing report; 404 until the opname is closed. */
	@Transactional(readOnly = true)
	public byte[] report(long id) {
		detail(id);
		return repository.report(id).orElseThrow(() -> Problems.notFound("Opname report", id));
	}

	@Transactional(readOnly = true)
	public OpnameView detail(long id) {
		var view = view(id);
		if (!canManage(view.group())) throw Problems.notFound("Opname", id);
		return view;
	}

	@Transactional(readOnly = true)
	public PageResponse<OpnameSummary> search(OpnameStatus status, String q, int page, int size) {
		Condition where = manageScope();
		if (status != null) where = where.and(OpnameRepository.status(status));
		if (q != null && !q.isBlank()) where = where.and(OpnameRepository.text(q));
		return repository.search(where, page, size);
	}

	OpnameView view(long id) {
		var h = repository.find(id).orElseThrow(() -> Problems.notFound("Opname", id));
		var paths = paths();
		var progress = repository.progress(id);
		var list = new ArrayList<OpnameView.LocationProgress>();
		repository.locations(id).forEach((locationId, auditors) -> {
			var c = progress.getOrDefault(locationId, new OpnameRepository.Counts(0, 0, 0, 0));
			list.add(new OpnameView.LocationProgress(locationId, paths.get(locationId), auditors, c.expected(), c.verified(), c.found(), c.mismatches()));
		});
		list.sort(Comparator.comparing(OpnameView.LocationProgress::locationName, Comparator.nullsLast(Comparator.naturalOrder())));
		return new OpnameView(h.id(), h.name(), h.periodStart(), h.periodEnd(), h.group(), h.status(), h.createdAt(), h.createdBy(),
				h.startedAt(), h.closedAt(), h.closedBy(), h.accuracy(), list);
	}

	/** {@code part} of {@code whole} in %, two decimals. */
	static BigDecimal percent(int part, int whole) {
		return BigDecimal.valueOf(part * 100L).divide(BigDecimal.valueOf(whole), 2, RoundingMode.HALF_UP);
	}

	boolean canManage(AssetGroup group) {
		var scopes = access.currentUser().scopes(Permission.OPNAME_MANAGE);
		return scopes.contains(Scope.ALL) || (group != null && scopes.contains(Scope.valueOf(group.name())));
	}

	/** "Site / Floor / Room" for every location. */
	Map<Long, String> paths() {
		var byId = new HashMap<Long, LocationView>();
		for (var l : locations.all()) byId.put(l.id(), l);
		var result = new HashMap<Long, String>();
		for (var start : byId.values()) {
			var path = new StringBuilder();
			for (var l = start; l != null; l = l.parentId() == null ? null : byId.get(l.parentId())) {
				path.insert(0, path.isEmpty() ? l.name() : l.name() + " / ");
			}
			result.put(start.id(), path.toString());
		}
		return result;
	}

	/** Auditors by location, after checking dates, locations (active, none inside another) and employees (active). */
	private Map<Long, List<Long>> validate(Input in) {
		if (in.periodEnd().isBefore(in.periodStart())) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PERIOD", "The period cannot end before it starts.");
		}
		var result = new LinkedHashMap<Long, List<Long>>();
		var covered = new HashMap<Long, Long>();
		for (var l : in.locations()) {
			if (result.containsKey(l.locationId())) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "DUPLICATE_LOCATION", "A location is listed twice.");
			}
			if (!locations.isActive(l.locationId())) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_LOCATION", "Every location must exist and be active.");
			}
			for (long inside : locations.withDescendants(l.locationId())) {
				if (covered.putIfAbsent(inside, l.locationId()) != null) {
					throw Problems.of(HttpStatus.BAD_REQUEST, "OVERLAPPING_LOCATIONS",
							"A location cannot be in scope together with a location that contains it.");
				}
			}
			var auditors = new LinkedHashSet<>(l.auditorIds() == null ? List.of() : l.auditorIds());
			for (long employee : auditors) {
				if (organisation.employee(employee).filter(e -> e.status() == EmployeeStatus.ACTIVE).isEmpty()) {
					throw Problems.of(HttpStatus.BAD_REQUEST, "INACTIVE_EMPLOYEE", "Every auditor must exist and be active.");
				}
			}
			result.put(l.locationId(), List.copyOf(auditors));
		}
		return result;
	}

	private OpnameView draft(long id) {
		var view = detail(id);
		if (view.status() != OpnameStatus.DRAFT) throw notDraft();
		return view;
	}

	private void requireManage(AssetGroup group) {
		if (!canManage(group)) {
			throw Problems.of(HttpStatus.FORBIDDEN, "OUT_OF_SCOPE",
					group == null ? "An opname for both groups needs the ALL scope." : "You cannot manage " + group + " opnames.");
		}
	}

	/** Opnames the user may manage, by group. */
	Condition manageScope() {
		var scopes = access.currentUser().scopes(Permission.OPNAME_MANAGE);
		if (scopes.contains(Scope.ALL)) return DSL.trueCondition();
		var groups = new HashSet<String>();
		for (var s : scopes) if (s == Scope.IT || s == Scope.COMPANY) groups.add(s.name());
		return OpnameRepository.groups(groups);
	}

	private static RuntimeException notDraft() {
		return Problems.of(HttpStatus.CONFLICT, "NOT_DRAFT", "Only a draft opname can be changed.");
	}

}
