package com.assethub.auditlog;

/** Kinds of change written to the audit log (FR-LOG-01). */
public enum AuditAction {
	CREATE,
	UPDATE,
	DELETE,
	STATUS_CHANGE,
	CHECK_OUT,
	CHECK_IN,
	APPROVAL_DECISION,
	PERMISSION_CHANGE,
	SECRET_VIEW
}
