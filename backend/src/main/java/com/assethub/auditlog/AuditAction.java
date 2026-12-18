package com.assethub.auditlog;

/** Kinds of change written to the audit log (FR-LOG-01). */
public enum AuditAction {
	CREATE,
	UPDATE,
	DELETE,
	STATUS_CHANGE,
	CHECK_OUT,
	CHECK_IN,
	SIGN, // a BAST signed (FR-CHK-05)
	PRINT, // a QR label printed (FR-QR-02)
	APPROVAL_DECISION,
	PERMISSION_CHANGE,
	SECRET_VIEW
}
