package com.assethub.auditlog;

import static com.assethub.shared.jooq.Tables.AUDIT_LOG;

import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import tools.jackson.databind.json.JsonMapper;

/** Call from every service that changes data. */
@Component
public class AuditLog {

	private final DSLContext dsl;

	private final JsonMapper json;

	AuditLog(DSLContext dsl, JsonMapper json) {
		this.dsl = dsl;
		this.json = json;
	}

	/**
	 * Writes one entry in the caller's transaction, so the log can never disagree with the data.
	 * {@code before}/{@code after} are serialised to JSON; pass null when there is no such state.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(AuditAction action, String entity, String entityId, Object before, Object after) {
		String subject = null;
		String name = null;
		if (SecurityContextHolder.getContext().getAuthentication() != null
				&& SecurityContextHolder.getContext().getAuthentication().getPrincipal() instanceof Jwt jwt) {
			subject = jwt.getSubject();
			name = jwt.getClaimAsString("preferred_username");
		}
		String ip = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes r
				? r.getRequest().getRemoteAddr() : null; // client IP: server.forward-headers-strategy applies X-Forwarded-For from Caddy

		dsl.insertInto(AUDIT_LOG)
			.set(AUDIT_LOG.ACTOR_SUBJECT, subject)
			.set(AUDIT_LOG.ACTOR_NAME, name)
			.set(AUDIT_LOG.ACTION, action.name())
			.set(AUDIT_LOG.ENTITY, entity)
			.set(AUDIT_LOG.ENTITY_ID, entityId)
			.set(AUDIT_LOG.BEFORE, toJson(before))
			.set(AUDIT_LOG.AFTER, toJson(after))
			.set(AUDIT_LOG.IP, ip)
			.execute();
	}

	private JSONB toJson(Object value) {
		return value == null ? null : JSONB.valueOf(json.writeValueAsString(value));
	}

}
