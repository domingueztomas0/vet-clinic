package com.tomas.vetclinic.employee;

import jakarta.validation.Valid;

import com.tomas.vetclinic.security.CurrentUser;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/employees")
@PreAuthorize("hasRole('ADMIN')")
public class EmployeeController {

	private final EmployeeService employeeService;
	private final CurrentUser currentUser;

	public EmployeeController(EmployeeService employeeService, CurrentUser currentUser) {
		this.employeeService = employeeService;
		this.currentUser = currentUser;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public EmployeeResponse create(@Valid @RequestBody CreateEmployeeRequest request) {
		return EmployeeResponse.from(employeeService.create(request));
	}

	@GetMapping("/{id}")
	public EmployeeResponse get(@PathVariable Long id) {
		return EmployeeResponse.from(employeeService.get(id));
	}

	@GetMapping
	public Page<EmployeeResponse> list(@RequestParam(required = false) Role role,
			@RequestParam(required = false) Boolean active,
			@PageableDefault(size = 20, sort = "id") Pageable pageable) {
		return employeeService.list(role, active, pageable).map(EmployeeResponse::from);
	}

	@PutMapping("/{id}")
	public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEmployeeRequest request) {
		return EmployeeResponse.from(employeeService.update(id, request, currentUser.id()));
	}

	@DeleteMapping("/{id}")
	public EmployeeResponse deactivate(@PathVariable Long id) {
		return EmployeeResponse.from(employeeService.deactivate(id, currentUser.id()));
	}
}
