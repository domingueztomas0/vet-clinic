package com.tomas.vetclinic.audit;

import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogController {

	private final AuditService auditService;

	public AuditLogController(AuditService auditService) {
		this.auditService = auditService;
	}

	@GetMapping
	public Page<AuditLogResponse> list(@RequestParam(required = false) String entityType,
			@RequestParam(required = false) Long entityId, @RequestParam(required = false) AuditAction action,
			@RequestParam(required = false) Long employeeId, @RequestParam(required = false) Instant from,
			@RequestParam(required = false) Instant to, @PageableDefault(size = 20) Pageable pageable) {
		return auditService.search(entityType, entityId, action, employeeId, from, to, pageable)
				.map(AuditLogResponse::from);
	}
}
