package com.assethub.stockopname.internal;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.assethub.access.AccessApi;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * Scan intake from the phone's offline queue (FR-AUD-03…05). A scan already received is accepted again without a
 * second row, so the phone can resend until it hears back (NFR-REL-04). A scan that can never be stored, e.g. for a
 * closed opname, is rejected with a code so the phone can show it instead of retrying forever.
 */
@Service
public class ScanService {

	private final OpnameRepository repository;

	private final AuditorService auditors;

	private final AccessApi access;

	private final AuditLog auditLog;

	ScanService(OpnameRepository repository, AuditorService auditors, AccessApi access, AuditLog auditLog) {
		this.auditLog = auditLog;
		this.repository = repository;
		this.auditors = auditors;
		this.access = access;
	}

	public record Scan(UUID clientUuid, long locationId, String tag, ScanResult result, String note, byte[] photo,
			String photoType, OffsetDateTime scannedAt) {
	}

	public record Receipt(List<UUID> accepted, List<Rejected> rejected) {
	}

	public record Rejected(UUID clientUuid, String code, String message) {
	}

	@Transactional
	public Receipt receive(long id, List<Scan> scans) {
		var accepted = new ArrayList<UUID>();
		var rejected = new ArrayList<Rejected>();
		var allowed = new HashMap<Long, ErrorResponseException>();   // per location: null when the user may scan it
		var user = access.currentUser().username();
		var now = OffsetDateTime.now();
		var scanned = new ArrayList<AuditLog.Change>();
		for (var s : scans) {
			var error = allowed.computeIfAbsent(s.locationId(), l -> check(id, l));
			if (error != null) {
				rejected.add(new Rejected(s.clientUuid(), code(error), error.getBody().getDetail()));
				continue;
			}
			var asset = repository.asset(s.tag().strip()).orElse(null);
			Long assetId = asset == null ? null : asset.value1();
			var scan = new OpnameRepository.NewScan(s.clientUuid(), id, s.locationId(), assetId,
					asset == null ? s.tag().strip() : asset.value2(), normalise(id, s, assetId), blankToNull(s.note()),
					s.photo(), s.photo() == null ? null : s.photoType(), s.scannedAt().isAfter(now) ? now : s.scannedAt(), user);
			// A scan sent again (the phone retries until it has the receipt) is accepted but stored and logged once.
			repository.insertScan(scan).ifPresent(scanId -> scanned.add(new AuditLog.Change(String.valueOf(scanId), null,
					Map.of("opnameId", id, "locationId", s.locationId(), "tag", scan.tag(), "result", scan.result(), "scannedAt", scan.scannedAt()))));
			accepted.add(s.clientUuid());
		}
		auditLog.recordAll(AuditAction.CREATE, "opname_scan", scanned);
		return new Receipt(accepted, rejected);
	}

	/**
	 * The phone cannot always know offline whether a tag is registered or expected elsewhere, so the server settles it:
	 * an unknown tag is NOT_REGISTERED, and a registered asset reported as not registered, or found where it is not
	 * expected, is WRONG_LOCATION.
	 */
	private ScanResult normalise(long id, Scan s, Long assetId) {
		if (assetId == null) return ScanResult.NOT_REGISTERED;
		if (s.result() == ScanResult.NOT_REGISTERED) return ScanResult.WRONG_LOCATION;
		if (s.result() == ScanResult.FOUND && !repository.isExpectedAt(id, assetId, s.locationId())) return ScanResult.WRONG_LOCATION;
		return s.result();
	}

	private ErrorResponseException check(long id, long locationId) {
		try {
			auditors.requireScan(id, locationId);
			return null;
		}
		catch (ErrorResponseException e) {
			return e;
		}
	}

	private static String code(ErrorResponseException e) {
		var props = e.getBody().getProperties();
		return props != null && props.get("code") instanceof String c ? c : "NOT_FOUND";
	}

	private static String blankToNull(String s) {
		return s == null || s.isBlank() ? null : s.strip();
	}

}
