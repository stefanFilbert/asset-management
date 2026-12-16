package com.assethub.handover.internal;

import static com.assethub.shared.jooq.Tables.HANDOVER_DOCUMENT;
import static com.assethub.shared.jooq.Tables.HANDOVER_NUMBER;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

import com.assethub.handover.Bast;
import com.assethub.shared.jooq.tables.records.HandoverDocumentRecord;
import org.jooq.DSLContext;
import org.jooq.JSONB;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

@Repository
class HandoverRepository {

	/** A stored document; {@code pdf} is null until it is signed. */
	record Doc(long id, String number, String direction, long assetId, Long receiverEmployeeId, Bast content, String status,
			OffsetDateTime tokenExpiresAt, byte[] pdf, String sha256, OffsetDateTime signedAt, OffsetDateTime createdAt) {
	}

	private final DSLContext dsl;

	private final JsonMapper json;

	HandoverRepository(DSLContext dsl, JsonMapper json) {
		this.dsl = dsl;
		this.json = json;
	}

	/** The next number of the series, gap-free: the row stays locked until the caller's transaction ends. */
	int nextSeq(String prefix) {
		return dsl.insertInto(HANDOVER_NUMBER)
			.set(HANDOVER_NUMBER.PREFIX, prefix)
			.set(HANDOVER_NUMBER.LAST_SEQ, 1)
			.onConflict(HANDOVER_NUMBER.PREFIX)
			.doUpdate()
			.set(HANDOVER_NUMBER.LAST_SEQ, HANDOVER_NUMBER.LAST_SEQ.plus(1))
			.returning(HANDOVER_NUMBER.LAST_SEQ)
			.fetchSingle(HANDOVER_NUMBER.LAST_SEQ);
	}

	long insertWaiting(String number, Bast b, long receiverEmployeeId, String tokenHash, OffsetDateTime expires, String actor) {
		var r = base(number, "OUT", b, actor);
		r.setReceiverEmployeeId(receiverEmployeeId);
		r.setStatus("WAITING");
		r.setTokenHash(tokenHash);
		r.setTokenExpiresAt(expires);
		return dsl.insertInto(HANDOVER_DOCUMENT).set(r).returning(HANDOVER_DOCUMENT.ID).fetchSingle(HANDOVER_DOCUMENT.ID);
	}

	long insertSigned(String number, String direction, Bast b, OffsetDateTime createdAt, byte[] pdf, String sha256,
			Map<String, Object> evidence, String actor) {
		var r = base(number, direction, b, actor);
		r.setStatus("SIGNED");
		r.setCreatedAt(createdAt);
		r.setPdf(pdf);
		r.setSha256(sha256);
		r.setEvidence(JSONB.valueOf(json.writeValueAsString(evidence)));
		r.setSignedAt(createdAt);
		return dsl.insertInto(HANDOVER_DOCUMENT).set(r).returning(HANDOVER_DOCUMENT.ID).fetchSingle(HANDOVER_DOCUMENT.ID);
	}

	private HandoverDocumentRecord base(String number, String direction, Bast b, String actor) {
		var r = dsl.newRecord(HANDOVER_DOCUMENT);
		r.setNumber(number);
		r.setDirection(direction);
		r.setAssetId(b.assetId());
		r.setAssetGroup(b.group().name());
		r.setContent(JSONB.valueOf(json.writeValueAsString(b)));
		r.setCreatedBy(actor);
		return r;
	}

	/** {@code forUpdate} locks the row, so two signatures on one document cannot both win. */
	Optional<Doc> find(long id, boolean forUpdate) {
		var q = dsl.selectFrom(HANDOVER_DOCUMENT).where(HANDOVER_DOCUMENT.ID.eq(id));
		return (forUpdate ? q.forUpdate() : q).fetchOptional(this::toDoc);
	}

	/** Locks the row, so two signatures on one document cannot both win. */
	Optional<Doc> findByTokenHash(String tokenHash, boolean forUpdate) {
		var q = dsl.selectFrom(HANDOVER_DOCUMENT).where(HANDOVER_DOCUMENT.TOKEN_HASH.eq(tokenHash));
		return (forUpdate ? q.forUpdate() : q).fetchOptional(this::toDoc);
	}

	/** False when the document is no longer waiting. */
	boolean newToken(long id, String tokenHash, OffsetDateTime expires) {
		return dsl.update(HANDOVER_DOCUMENT)
			.set(HANDOVER_DOCUMENT.TOKEN_HASH, tokenHash)
			.set(HANDOVER_DOCUMENT.TOKEN_EXPIRES_AT, expires)
			.where(HANDOVER_DOCUMENT.ID.eq(id).and(HANDOVER_DOCUMENT.STATUS.eq("WAITING")))
			.execute() == 1;
	}

	void sign(long id, byte[] pdf, String sha256, Map<String, Object> evidence, OffsetDateTime at) {
		dsl.update(HANDOVER_DOCUMENT)
			.set(HANDOVER_DOCUMENT.STATUS, "SIGNED")
			.set(HANDOVER_DOCUMENT.PDF, pdf)
			.set(HANDOVER_DOCUMENT.SHA256, sha256)
			.set(HANDOVER_DOCUMENT.EVIDENCE, JSONB.valueOf(json.writeValueAsString(evidence)))
			.set(HANDOVER_DOCUMENT.SIGNED_AT, at)
			.where(HANDOVER_DOCUMENT.ID.eq(id))
			.execute();
	}

	/** True when a waiting document was voided. */
	boolean voidIfWaiting(long id) {
		return dsl.update(HANDOVER_DOCUMENT)
			.set(HANDOVER_DOCUMENT.STATUS, "VOID")
			.where(HANDOVER_DOCUMENT.ID.eq(id).and(HANDOVER_DOCUMENT.STATUS.eq("WAITING")))
			.execute() == 1;
	}

	private Doc toDoc(HandoverDocumentRecord r) {
		return new Doc(r.getId(), r.getNumber(), r.getDirection(), r.getAssetId(), r.getReceiverEmployeeId(),
				json.readValue(r.getContent().data(), Bast.class), r.getStatus(), r.getTokenExpiresAt(), r.getPdf(), r.getSha256(),
				r.getSignedAt(), r.getCreatedAt());
	}

}
