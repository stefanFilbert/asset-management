package com.assethub.organisation.internal;

import java.util.List;
import java.util.Objects;

import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.organisation.DepartmentView;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DepartmentService {

	private final DepartmentRepository repository;

	private final AuditLog auditLog;

	DepartmentService(DepartmentRepository repository, AuditLog auditLog) {
		this.repository = repository;
		this.auditLog = auditLog;
	}

	public List<DepartmentView> list(boolean includeInactive) {
		return repository.findAll(includeInactive);
	}

	@Transactional
	public DepartmentView create(DepartmentView d) {
		check(null, d);
		var created = get(repository.insert(d));
		auditLog.record(AuditAction.CREATE, "department", String.valueOf(created.id()), null, created);
		return created;
	}

	@Transactional
	public DepartmentView update(long id, DepartmentView d) {
		var before = get(id);
		check(id, d);
		repository.update(id, d);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "department", String.valueOf(id), before, after);
		return after;
	}

	/** Finance may change only the cost centre (FR-DEP-07). */
	@Transactional
	public DepartmentView updateCostCentre(long id, String costCentre) {
		var before = get(id);
		repository.updateCostCentre(id, costCentre);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "department", String.valueOf(id), before, after);
		return after;
	}

	private void check(Long id, DepartmentView d) {
		if (d.parentId() != null) {
			if (!repository.isActive(d.parentId())) {
				throw invalid("INVALID_PARENT", "The parent department must exist and be active.");
			}
			// Walk up from the new parent: meeting this department means a cycle.
			var parents = repository.parents();
			for (Long p = d.parentId(); p != null; p = parents.get(p)) {
				if (p.equals(id)) {
					throw invalid("INVALID_PARENT", "A department cannot sit under itself or one of its sub-departments.");
				}
			}
		}
		for (var employee : new Long[] { d.headEmployeeId(), d.backupApproverId() }) {
			if (employee != null && !repository.activeEmployeeExists(employee)) {
				throw invalid("INVALID_EMPLOYEE", "Head and backup approver must be active employees.");
			}
		}
		if (d.headEmployeeId() != null && Objects.equals(d.headEmployeeId(), d.backupApproverId())) {
			throw invalid("INVALID_EMPLOYEE", "The backup approver must be someone other than the head.");
		}
		if (!repository.allActiveSites(d.siteIds())) {
			throw invalid("INVALID_SITE", "Every site must be an active location of kind SITE.");
		}
	}

	DepartmentView get(long id) {
		return repository.find(id).orElseThrow(() -> Problems.notFound("Department", id));
	}

	private static RuntimeException invalid(String code, String detail) {
		return Problems.of(HttpStatus.BAD_REQUEST, code, detail);
	}

}
