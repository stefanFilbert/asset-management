package com.assethub.organisation;

import java.util.List;
import java.util.Optional;

import com.assethub.access.CurrentUser;
import com.assethub.organisation.internal.DepartmentService;
import com.assethub.organisation.internal.EmployeeService;
import org.springframework.stereotype.Component;

/** Entry point for other modules. */
@Component
public class OrganisationApi {

	private final EmployeeService employees;

	private final DepartmentService departments;

	OrganisationApi(EmployeeService employees, DepartmentService departments) {
		this.employees = employees;
		this.departments = departments;
	}

	/** The signed-in user's employee record; empty when there is none with their verified email. */
	public Optional<EmployeeView> employeeOf(CurrentUser user) {
		return employees.linked(user.subject(), user.email(), user.emailVerified());
	}

	public Optional<EmployeeView> employee(long employeeId) {
		return employees.find(employeeId);
	}

	public boolean isActiveDepartment(long departmentId) {
		return employees.isActiveDepartment(departmentId);
	}

	/** Active departments, for looking departments up by code or name (importing). */
	public List<DepartmentView> activeDepartments() {
		return departments.list(false);
	}

}
