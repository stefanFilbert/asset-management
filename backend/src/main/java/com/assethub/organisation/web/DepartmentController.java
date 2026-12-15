package com.assethub.organisation.web;

import java.util.List;

import com.assethub.organisation.DepartmentView;
import com.assethub.organisation.internal.DepartmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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

/** Departments (FR-DEP-01/02/04/07). Everyone signed in can read; Admin edits all, Finance only the cost centre. */
@Tag(name = "departments")
@RestController
@RequestMapping("/api/v1/departments")
class DepartmentController {

	private final DepartmentService service;

	DepartmentController(DepartmentService service) {
		this.service = service;
	}

	@GetMapping
	List<DepartmentView> listDepartments(@RequestParam(defaultValue = "false") boolean includeInactive) {
		return service.list(includeInactive);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE')")
	DepartmentView createDepartment(@RequestBody @Valid DepartmentRequest body) {
		return service.create(body.toView());
	}

	@PutMapping("/{id}")
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE')")
	DepartmentView updateDepartment(@PathVariable long id, @RequestBody @Valid DepartmentRequest body) {
		return service.update(id, body.toView());
	}

	@PutMapping("/{id}/cost-centre")
	@PreAuthorize("@access.can('DEPARTMENT_MANAGE') or @access.can('DEPARTMENT_COST_CENTRE_EDIT')")
	DepartmentView updateDepartmentCostCentre(@PathVariable long id, @RequestBody @Valid CostCentreRequest body) {
		return service.updateCostCentre(id, body.costCentre());
	}

	record DepartmentRequest(
			@NotBlank @Size(max = 20) String code,
			@NotBlank @Size(max = 120) String name,
			Long parentId,
			Long headEmployeeId,
			Long backupApproverId,
			Boolean headAway,
			@Size(max = 32) String costCentre,
			@NotNull List<@NotNull Long> siteIds,
			Boolean active) {

		DepartmentView toView() {
			return new DepartmentView(0, code.strip(), name.strip(), parentId, headEmployeeId, null, backupApproverId, null,
					Boolean.TRUE.equals(headAway), costCentre, siteIds.stream().distinct().toList(), active == null || active);
		}
	}

	record CostCentreRequest(@Size(max = 32) String costCentre) {
	}

}
