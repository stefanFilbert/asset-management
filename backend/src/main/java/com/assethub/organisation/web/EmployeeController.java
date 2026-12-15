package com.assethub.organisation.web;

import java.time.LocalDate;

import com.assethub.organisation.EmployeeStatus;
import com.assethub.organisation.EmployeeView;
import com.assethub.organisation.internal.EmployeeService;
import com.assethub.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Employees are personal data (UU PDP): only roles that manage departments or hand over assets can list them. */
@Tag(name = "employees")
@RestController
@RequestMapping("/api/v1/employees")
class EmployeeController {

	private final EmployeeService service;

	EmployeeController(EmployeeService service) {
		this.service = service;
	}

	@GetMapping
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE') or @access.can('ASSET_CHECKOUT')")
	PageResponse<EmployeeView> searchEmployees(@RequestParam(required = false) String q,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.search(q, page, size);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE')")
	EmployeeView createEmployee(@RequestBody @Valid EmployeeRequest body) {
		return service.create(body.toView());
	}

	@PutMapping("/{id}")
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE')")
	EmployeeView updateEmployee(@PathVariable long id, @RequestBody @Valid EmployeeRequest body) {
		return service.update(id, body.toView());
	}

	record EmployeeRequest(
			@NotBlank @Size(max = 160) String name,
			@NotBlank @Email @Size(max = 254) String email,
			@Size(max = 32) String phone,
			@Size(max = 120) String jobTitle,
			Long departmentId,
			@NotNull EmployeeStatus status,
			LocalDate lastDay) {

		EmployeeView toView() {
			return new EmployeeView(0, name.strip(), email.strip(), phone, jobTitle, departmentId, status, lastDay);
		}
	}

}
