package com.assethub.auditlog;

import java.time.OffsetDateTime;

import tools.jackson.databind.JsonNode;

/** One audit log entry; {@code before}/{@code after} are the JSON the changing service recorded. */
public record AuditLogEntry(long id, OffsetDateTime at, String actorSubject, String actorName, String action,
		String entity, String entityId, JsonNode before, JsonNode after, String ip) {
}
