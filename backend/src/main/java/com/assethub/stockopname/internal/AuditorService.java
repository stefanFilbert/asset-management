package com.assethub.stockopname.internal;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import com.assethub.access.AccessApi;
import com.assethub.organisation.EmployeeView;
import com.assethub.organisation.OrganisationApi;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The phone side of an opname (FR-AUD-03…06). A location may be scanned by its auditors and by anyone who manages the
 * opname; others get a 404.
 */
@Service
public class AuditorService {

	private final OpnameRepository repository;

	private final OpnameService opnames;

	private final OrganisationApi organisation;

	private final AccessApi access;

	AuditorService(OpnameRepository repository, OpnameService opnames, OrganisationApi organisation, AccessApi access) {
		this.repository = repository;
		this.opnames = opnames;
		this.organisation = organisation;
		this.access = access;
	}

	/** In-progress opnames with the locations the user may scan. */
	@Transactional // not read-only: the employee's first sign-in links their employee record
	public List<MyOpnameView> mine() {
		var audited = employee().map(e -> repository.auditedBy(e.id())).orElse(new LinkedHashMap<>());
		var managed = Set.copyOf(repository.inProgress(opnames.manageScope()));
		var ids = new TreeSet<Long>(Comparator.reverseOrder());
		ids.addAll(audited.keySet());
		ids.addAll(managed);
		return ids.stream().map(id -> {
			var view = opnames.view(id);
			var mine = view.locations().stream()
				.filter(l -> managed.contains(id) || audited.getOrDefault(id, Set.of()).contains(l.locationId()))
				.toList();
			return new MyOpnameView(view.id(), view.name(), view.periodStart(), view.periodEnd(), view.group(), mine);
		}).toList();
	}

	/** The expected assets of one location, to cache on the phone (FR-AUD-06). */
	@Transactional
	public List<ExpectedAssetView> expected(long id, long locationId) {
		requireScan(id, locationId);
		return repository.expected(id, locationId, opnames.paths());
	}

	/** The opname, when it is in progress and the user may scan {@code locationId} in it. */
	OpnameRepository.Header requireScan(long id, long locationId) {
		var h = repository.find(id).orElseThrow(() -> Problems.notFound("Opname", id));
		boolean allowed = opnames.canManage(h.group()) || employee().map(e -> repository.isAuditor(id, locationId, e.id())).orElse(false);
		if (!allowed || !repository.locations(id).containsKey(locationId)) throw Problems.notFound("Opname location", id + "/" + locationId);
		if (h.status() != OpnameStatus.IN_PROGRESS) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_IN_PROGRESS", "This opname is not in progress.");
		}
		return h;
	}

	private Optional<EmployeeView> employee() {
		return organisation.employeeOf(access.currentUser());
	}

}
