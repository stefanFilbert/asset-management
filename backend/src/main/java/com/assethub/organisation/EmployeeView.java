package com.assethub.organisation;

import java.time.LocalDate;

public record EmployeeView(long id, String name, String email, String phone, String jobTitle, Long departmentId,
		EmployeeStatus status, LocalDate lastDay) {
}
