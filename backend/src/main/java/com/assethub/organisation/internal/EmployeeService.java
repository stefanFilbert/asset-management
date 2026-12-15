package com.assethub.organisation.internal;

import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.organisation.EmployeeView;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmployeeService {

	private final EmployeeRepository repository;

	private final DepartmentRepository departments;

	private final AuditLog auditLog;

	EmployeeService(EmployeeRepository repository, DepartmentRepository departments, AuditLog auditLog) {
		this.repository = repository;
		this.departments = departments;
		this.auditLog = auditLog;
	}

	public PageResponse<EmployeeView> search(String q, int page, int size) {
		return repository.search(q, page, size);
	}

	@Transactional
	public EmployeeView create(EmployeeView e) {
		checkDepartment(e);
		var created = get(repository.insert(e));
		auditLog.record(AuditAction.CREATE, "employee", String.valueOf(created.id()), null, created);
		return created;
	}

	@Transactional
	public EmployeeView update(long id, EmployeeView e) {
		var before = get(id);
		checkDepartment(e);
		repository.update(id, e);
		var after = get(id);
		auditLog.record(AuditAction.UPDATE, "employee", String.valueOf(id), before, after);
		return after;
	}

	private void checkDepartment(EmployeeView e) {
		if (e.departmentId() != null && !departments.isActive(e.departmentId())) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_DEPARTMENT", "The department must exist and be active.");
		}
	}

	private EmployeeView get(long id) {
		return repository.find(id).orElseThrow(() -> Problems.notFound("Employee", id));
	}

}
