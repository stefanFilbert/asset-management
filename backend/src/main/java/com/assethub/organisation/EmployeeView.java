package com.assethub.organisation;

import java.time.LocalDate;

public record EmployeeView(long id, String name, String email, String phone, String jobTitle, EmployeeStatus status,
		LocalDate lastDay) {
}
