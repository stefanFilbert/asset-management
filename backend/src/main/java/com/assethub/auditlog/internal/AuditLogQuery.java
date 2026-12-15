package com.assethub.auditlog.internal;

import static com.assethub.shared.jooq.Tables.AUDIT_LOG;

import java.time.OffsetDateTime;
import java.util.ArrayList;

import com.assethub.shared.web.PageResponse;
import org.jooq.Condition;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class AuditLogQuery {

	private final DSLContext dsl;

	private final JsonMapper json;

	AuditLogQuery(DSLContext dsl, JsonMapper json) {
		this.dsl = dsl;
		this.json = json;
	}

	public PageResponse<AuditLogEntry> search(Filter f, int page, int size) {
		var where = new ArrayList<Condition>();
		if (f.actor() != null) {
			where.add(AUDIT_LOG.ACTOR_SUBJECT.eq(f.actor()).or(AUDIT_LOG.ACTOR_NAME.containsIgnoreCase(f.actor())));
		}
		if (f.entity() != null) where.add(AUDIT_LOG.ENTITY.eq(f.entity()));
		if (f.entityId() != null) where.add(AUDIT_LOG.ENTITY_ID.eq(f.entityId()));
		if (f.from() != null) where.add(AUDIT_LOG.AT.ge(f.from()));
		if (f.to() != null) where.add(AUDIT_LOG.AT.lt(f.to()));

		long total = dsl.fetchCount(AUDIT_LOG, where);
		var items = dsl.selectFrom(AUDIT_LOG)
			.where(where)
			.orderBy(AUDIT_LOG.AT.desc(), AUDIT_LOG.ID.desc())
			.limit(size)
			.offset((long) page * size)
			.fetch(r -> new AuditLogEntry(r.getId(), r.getAt(), r.getActorSubject(), r.getActorName(), r.getAction(),
					r.getEntity(), r.getEntityId(), toNode(r.getBefore()), toNode(r.getAfter()), r.getIp()));
		return new PageResponse<>(items, page, size, total);
	}

	private JsonNode toNode(JSONB value) {
		return value == null ? null : json.readTree(value.data());
	}

	/** All fields optional; {@code to} is exclusive. */
	public record Filter(String actor, String entity, String entityId, OffsetDateTime from, OffsetDateTime to) {
	}

	public record AuditLogEntry(long id, OffsetDateTime at, String actorSubject, String actorName, String action,
			String entity, String entityId, JsonNode before, JsonNode after, String ip) {
	}

}
