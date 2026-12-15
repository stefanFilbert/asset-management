package com.assethub.auditlog.web;

import java.time.OffsetDateTime;

import com.assethub.auditlog.internal.AuditLogQuery;
import com.assethub.auditlog.internal.AuditLogQuery.AuditLogEntry;
import com.assethub.auditlog.internal.AuditLogQuery.Filter;
import com.assethub.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "audit-log")
@RestController
@RequestMapping("/api/v1/audit-log")
class AuditLogController {

	private final AuditLogQuery query;

	AuditLogController(AuditLogQuery query) {
		this.query = query;
	}

	/** Search by user, entity and date, newest first (FR-LOG-02). */
	@GetMapping
	@PreAuthorize("@access.can('AUDIT_LOG_VIEW')")
	PageResponse<AuditLogEntry> searchAuditLog(
			@RequestParam(required = false) String actor,
			@RequestParam(required = false) String entity,
			@RequestParam(required = false) String entityId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
			@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return query.search(new Filter(actor, entity, entityId, from, to), page, size);
	}

}
