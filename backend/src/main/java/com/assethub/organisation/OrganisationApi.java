package com.assethub.organisation;

import java.util.Optional;

import com.assethub.access.CurrentUser;
import com.assethub.organisation.internal.EmployeeService;
import org.springframework.stereotype.Component;

/** Entry point for other modules. */
@Component
public class OrganisationApi {

	private final EmployeeService employees;

	OrganisationApi(EmployeeService employees) {
		this.employees = employees;
	}

	/** The signed-in user's employee record; empty when there is none with their verified email. */
	public Optional<EmployeeView> employeeOf(CurrentUser user) {
		return employees.linked(user.subject(), user.email(), user.emailVerified());
	}

	public boolean isActiveDepartment(long departmentId) {
		return employees.isActiveDepartment(departmentId);
	}

}
