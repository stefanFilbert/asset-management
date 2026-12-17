package com.assethub.stockopname.internal;

import java.util.Map;

import com.assethub.access.AccessApi;
import com.assethub.asset.AssetApi;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.shared.web.PageResponse;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reviewing and resolving mismatches (FR-AUD-08), in progress or after the opname is closed. */
@Service
public class MismatchService {

	private final OpnameRepository repository;

	private final OpnameService opnames;

	private final AssetApi assets;

	private final AccessApi access;

	private final AuditLog auditLog;

	MismatchService(OpnameRepository repository, OpnameService opnames, AssetApi assets, AccessApi access, AuditLog auditLog) {
		this.repository = repository;
		this.opnames = opnames;
		this.assets = assets;
		this.access = access;
		this.auditLog = auditLog;
	}

	@Transactional(readOnly = true)
	public PageResponse<MismatchView> search(long id, Long locationId, boolean openOnly, int page, int size) {
		opnames.detail(id);
		return repository.mismatches(id, locationId, openOnly, opnames.paths(), page, size);
	}

	/** {@code locationId}: where UPDATE_LOCATION moves the asset; required for that action only. */
	@Transactional
	public void resolve(long id, long scanId, Resolution resolution, Long locationId, String note) {
		if (opnames.detail(id).status() == OpnameStatus.DRAFT) throw Problems.notFound("Scan", scanId);
		var scan = repository.scan(id, scanId).orElseThrow(() -> Problems.notFound("Scan", scanId));
		if (scan.result() == ScanResult.FOUND) {
			throw Problems.of(HttpStatus.CONFLICT, "NOT_A_MISMATCH", "This scan matched; there is nothing to resolve.");
		}
		if (scan.resolvedAt() != null) throw alreadyResolved();
		if (resolution == Resolution.UPDATE_LOCATION) {
			if (scan.assetId() == null || locationId == null) {
				throw Problems.of(HttpStatus.BAD_REQUEST, "LOCATION_REQUIRED", "Moving needs a registered asset and a location.");
			}
			assets.relocate(scan.tag(), locationId);
		}
		var clean = note == null || note.isBlank() ? null : note.strip();
		if (!repository.resolve(scanId, resolution, clean, access.currentUser().username())) throw alreadyResolved();
		auditLog.record(AuditAction.UPDATE, "opname_scan", String.valueOf(scanId), null,
				Map.of("opnameId", id, "tag", scan.tag(), "resolution", resolution, "note", clean == null ? "" : clean));
	}

	@Transactional(readOnly = true)
	public ScanPhoto photo(long id, long scanId) {
		opnames.detail(id);
		return repository.photo(id, scanId).orElseThrow(() -> Problems.notFound("Photo", scanId));
	}

	private static RuntimeException alreadyResolved() {
		return Problems.of(HttpStatus.CONFLICT, "ALREADY_RESOLVED", "This mismatch has already been resolved.");
	}

}
