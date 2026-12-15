package com.assethub.organisation.internal;

import static com.assethub.shared.jooq.Tables.EMPLOYEE;

import java.util.Optional;

import com.assethub.organisation.EmployeeStatus;
import com.assethub.organisation.EmployeeView;
import com.assethub.shared.jooq.tables.records.EmployeeRecord;
import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
class EmployeeRepository {

	private final DSLContext dsl;

	EmployeeRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	PageResponse<EmployeeView> search(String q, int page, int size) {
		Condition where = q == null || q.isBlank() ? DSL.noCondition()
				: EMPLOYEE.NAME.containsIgnoreCase(q.strip()).or(EMPLOYEE.EMAIL.containsIgnoreCase(q.strip()));
		long total = dsl.fetchCount(EMPLOYEE, where);
		var items = dsl.selectFrom(EMPLOYEE)
			.where(where)
			.orderBy(EMPLOYEE.NAME, EMPLOYEE.ID)
			.limit(size)
			.offset((long) page * size)
			.fetch(EmployeeRepository::toView);
		return new PageResponse<>(items, page, size, total);
	}

	Optional<EmployeeView> find(long id) {
		return dsl.selectFrom(EMPLOYEE).where(EMPLOYEE.ID.eq(id)).fetchOptional(EmployeeRepository::toView);
	}

	Optional<EmployeeView> findBySubject(String subject) {
		return dsl.selectFrom(EMPLOYEE).where(EMPLOYEE.IDP_SUBJECT.eq(subject)).fetchOptional(EmployeeRepository::toView);
	}

	/** Links an active, not yet linked employee with this email to the SSO subject. */
	Optional<Long> linkByEmail(String subject, String email) {
		return dsl.update(EMPLOYEE)
			.set(EMPLOYEE.IDP_SUBJECT, subject)
			.where(EMPLOYEE.IDP_SUBJECT.isNull())
			.and(DSL.lower(EMPLOYEE.EMAIL).eq(email.toLowerCase()))
			.and(EMPLOYEE.STATUS.eq(EmployeeStatus.ACTIVE.name()))
			.returning(EMPLOYEE.ID)
			.fetchOptional(EMPLOYEE.ID);
	}

	long insert(EmployeeView e) {
		return dsl.insertInto(EMPLOYEE).set(fields(e)).returning(EMPLOYEE.ID).fetchSingle(EMPLOYEE.ID);
	}

	void update(long id, EmployeeView e) {
		dsl.update(EMPLOYEE).set(fields(e)).where(EMPLOYEE.ID.eq(id)).execute();
	}

	private EmployeeRecord fields(EmployeeView e) {
		var r = dsl.newRecord(EMPLOYEE);
		r.setName(e.name());
		r.setEmail(e.email());
		r.setPhone(e.phone());
		r.setJobTitle(e.jobTitle());
		r.setDepartmentId(e.departmentId());
		r.setStatus(e.status().name());
		r.setLastDay(e.lastDay());
		r.changed(EMPLOYEE.ID, false);
		return r;
	}

	private static EmployeeView toView(EmployeeRecord r) {
		return new EmployeeView(r.getId(), r.getName(), r.getEmail(), r.getPhone(), r.getJobTitle(), r.getDepartmentId(),
				EmployeeStatus.valueOf(r.getStatus()), r.getLastDay());
	}

}
