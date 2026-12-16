package com.assethub.handover;

import com.assethub.handover.internal.HandoverService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Entry point for other modules (assignment): BASTs for check-out and check-in. All join the caller's transaction. */
@Component
public class HandoverApi {

	private final HandoverService service;

	HandoverApi(HandoverService service) {
		this.service = service;
	}

	/** A check-out BAST waiting for the receiver; the signing link is emailed after commit. Returns the document id. */
	@Transactional(propagation = Propagation.MANDATORY)
	public long requestSignature(Bast bast, long receiverEmployeeId) {
		return service.requestSignature(bast, receiverEmployeeId);
	}

	/**
	 * A BAST recorded as signed by the current staff member: a return, or a check-out to a location with nobody to
	 * sign. Returns the document id.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public long recordByStaff(Bast bast, boolean checkOut) {
		return service.recordByStaff(bast, checkOut);
	}

	/** A new signing link; the old one stops working. 409 NOT_WAITING when the BAST is signed or void. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void resendLink(long documentId) {
		service.resendLink(documentId);
	}

	/** Voids a BAST still waiting for its signature, e.g. when the asset comes back first. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void voidIfWaiting(long documentId) {
		service.voidIfWaiting(documentId);
	}

}
