package com.assethub.organisation.internal;

import static com.assethub.shared.jooq.Tables.DEPARTMENT;
import static com.assethub.shared.jooq.Tables.DEPARTMENT_SITE;
import static com.assethub.shared.jooq.Tables.EMPLOYEE;
import static com.assethub.shared.jooq.Tables.LOCATION;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.assethub.organisation.DepartmentView;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

@Repository
class DepartmentRepository {

	private static final com.assethub.shared.jooq.tables.Employee HEAD = EMPLOYEE.as("head");

	private static final com.assethub.shared.jooq.tables.Employee BACKUP = EMPLOYEE.as("backup");

	private final DSLContext dsl;

	DepartmentRepository(DSLContext dsl) {
		this.dsl = dsl;
	}

	List<DepartmentView> findAll(boolean includeInactive) {
		return find(includeInactive ? DSL.noCondition() : DEPARTMENT.ACTIVE.isTrue());
	}

	Optional<DepartmentView> find(long id) {
		return find(DEPARTMENT.ID.eq(id)).stream().findFirst();
	}

	private List<DepartmentView> find(Condition where) {
		var sites = DSL.field(DSL.select(DSL.coalesce(DSL.arrayAgg(DEPARTMENT_SITE.LOCATION_ID), DSL.array(new Long[0])))
			.from(DEPARTMENT_SITE).where(DEPARTMENT_SITE.DEPARTMENT_ID.eq(DEPARTMENT.ID)));
		return dsl.select(DEPARTMENT.asterisk(), HEAD.NAME, BACKUP.NAME, sites)
			.from(DEPARTMENT)
			.leftJoin(HEAD).on(HEAD.ID.eq(DEPARTMENT.HEAD_EMPLOYEE_ID))
			.leftJoin(BACKUP).on(BACKUP.ID.eq(DEPARTMENT.BACKUP_APPROVER_ID))
			.where(where)
			.orderBy(DEPARTMENT.NAME)
			.fetch(r -> new DepartmentView(r.get(DEPARTMENT.ID), r.get(DEPARTMENT.CODE), r.get(DEPARTMENT.NAME),
					r.get(DEPARTMENT.PARENT_ID), r.get(DEPARTMENT.HEAD_EMPLOYEE_ID), r.get(HEAD.NAME),
					r.get(DEPARTMENT.BACKUP_APPROVER_ID), r.get(BACKUP.NAME), r.get(DEPARTMENT.HEAD_AWAY),
					r.get(DEPARTMENT.COST_CENTRE), List.of(r.get(sites)), r.get(DEPARTMENT.ACTIVE)));
	}

	/** department id → parent id, for cycle checks. */
	Map<Long, Long> parents() {
		var map = new HashMap<Long, Long>();
		dsl.select(DEPARTMENT.ID, DEPARTMENT.PARENT_ID).from(DEPARTMENT).forEach(r -> map.put(r.value1(), r.value2()));
		return map;
	}

	boolean isActive(long id) {
		return dsl.fetchExists(DEPARTMENT, DEPARTMENT.ID.eq(id).and(DEPARTMENT.ACTIVE.isTrue()));
	}

	boolean activeEmployeeExists(long id) {
		return dsl.fetchExists(EMPLOYEE, EMPLOYEE.ID.eq(id).and(EMPLOYEE.STATUS.eq("ACTIVE")));
	}

	/** Read-only look at the location module's table: every id must be an active site. */
	boolean allActiveSites(Collection<Long> ids) {
		return ids.isEmpty() || dsl.fetchCount(LOCATION,
				LOCATION.ID.in(ids).and(LOCATION.KIND.eq("SITE")).and(LOCATION.ACTIVE.isTrue())) == ids.size();
	}

	long insert(DepartmentView d) {
		long id = dsl.insertInto(DEPARTMENT)
			.set(DEPARTMENT.CODE, d.code())
			.set(DEPARTMENT.NAME, d.name())
			.set(DEPARTMENT.PARENT_ID, d.parentId())
			.set(DEPARTMENT.HEAD_EMPLOYEE_ID, d.headEmployeeId())
			.set(DEPARTMENT.BACKUP_APPROVER_ID, d.backupApproverId())
			.set(DEPARTMENT.HEAD_AWAY, d.headAway())
			.set(DEPARTMENT.COST_CENTRE, d.costCentre())
			.returning(DEPARTMENT.ID)
			.fetchSingle(DEPARTMENT.ID);
		replaceSites(id, d.siteIds());
		return id;
	}

	void update(long id, DepartmentView d) {
		dsl.update(DEPARTMENT)
			.set(DEPARTMENT.CODE, d.code())
			.set(DEPARTMENT.NAME, d.name())
			.set(DEPARTMENT.PARENT_ID, d.parentId())
			.set(DEPARTMENT.HEAD_EMPLOYEE_ID, d.headEmployeeId())
			.set(DEPARTMENT.BACKUP_APPROVER_ID, d.backupApproverId())
			.set(DEPARTMENT.HEAD_AWAY, d.headAway())
			.set(DEPARTMENT.COST_CENTRE, d.costCentre())
			.set(DEPARTMENT.ACTIVE, d.active())
			.where(DEPARTMENT.ID.eq(id))
			.execute();
		replaceSites(id, d.siteIds());
	}

	void updateCostCentre(long id, String costCentre) {
		dsl.update(DEPARTMENT).set(DEPARTMENT.COST_CENTRE, costCentre).where(DEPARTMENT.ID.eq(id)).execute();
	}

	private void replaceSites(long id, List<Long> siteIds) {
		dsl.deleteFrom(DEPARTMENT_SITE).where(DEPARTMENT_SITE.DEPARTMENT_ID.eq(id)).execute();
		var insert = dsl.insertInto(DEPARTMENT_SITE, DEPARTMENT_SITE.DEPARTMENT_ID, DEPARTMENT_SITE.LOCATION_ID);
		siteIds.forEach(s -> insert.values(id, s));
		if (!siteIds.isEmpty()) {
			insert.execute();
		}
	}

}
