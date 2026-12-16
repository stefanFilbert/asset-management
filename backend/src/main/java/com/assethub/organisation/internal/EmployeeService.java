package com.assethub.organisation.internal;

import java.util.Map;
import java.util.Optional;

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

	/**
	 * The employee record of a signed-in user. On first use it is linked by email, but only when the identity
	 * provider has verified that email, so nobody can claim another person's record by changing their own email.
	 */
	@Transactional
	public Optional<EmployeeView> linked(String subject, String email, boolean emailVerified) {
		var found = repository.findBySubject(subject);
		if (found.isPresent() || email == null || !emailVerified) {
			return found;
		}
		var id = repository.linkByEmail(subject, email);
		id.ifPresent(i -> auditLog.record(AuditAction.UPDATE, "employee", String.valueOf(i), null, Map.of("idpSubject", subject)));
		return id.flatMap(repository::find);
	}

	public Optional<EmployeeView> find(long id) {
		return repository.find(id);
	}

	public boolean isActiveDepartment(long id) {
		return departments.isActive(id);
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
