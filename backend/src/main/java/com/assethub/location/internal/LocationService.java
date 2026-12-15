package com.assethub.location.internal;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.location.LocationKind;
import com.assethub.location.LocationView;
import com.assethub.shared.Trees;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LocationService {

	private final LocationRepository repository;

	private final AuditLog auditLog;

	LocationService(LocationRepository repository, AuditLog auditLog) {
		this.repository = repository;
		this.auditLog = auditLog;
	}

	public List<LocationView> list(boolean includeInactive) {
		return repository.findAll(includeInactive);
	}

	public Optional<LocationView> find(long id) {
		return repository.find(id);
	}

	public Set<Long> withDescendants(long id) {
		return Trees.withDescendants(id, repository.findAll(true), LocationView::id, LocationView::parentId);
	}

	/** A site has no parent, a floor sits in a site, a room in a floor; the parent must be active. */
	@Transactional
	public LocationView create(Long parentId, LocationKind kind, String name) {
		if (kind.parentKind() == null) {
			if (parentId != null) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PARENT", "A site cannot have a parent.");
			}
		}
		else {
			var parent = parentId == null ? null : repository.find(parentId).orElse(null);
			if (parent == null || parent.kind() != kind.parentKind() || !parent.active()) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_PARENT",
						"A " + kind + " needs an active " + kind.parentKind() + " as parent.");
			}
		}
		var created = get(repository.insert(parentId, kind, name.strip()));
		auditLog.record(AuditAction.CREATE, "location", String.valueOf(created.id()), null, created);
		return created;
	}

	/** Rename, deactivate or reactivate. Children must be deactivated first; a child cannot be active under an inactive parent. */
	@Transactional
	public LocationView update(long id, String name, boolean active) {
		var before = get(id);
		if (before.active() && !active && repository.hasActiveChildren(id)) {
			throw Problems.of(HttpStatus.CONFLICT, "HAS_ACTIVE_CHILDREN", "Deactivate the locations inside it first.");
		}
		if (!before.active() && active && before.parentId() != null && !get(before.parentId()).active()) {
			throw Problems.of(HttpStatus.CONFLICT, "PARENT_INACTIVE", "Activate the parent location first.");
		}
		repository.update(id, name.strip(), active);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "location", String.valueOf(id), before, after);
		return after;
	}

	private LocationView get(long id) {
		return repository.find(id).orElseThrow(() -> Problems.notFound("Location", id));
	}

}
