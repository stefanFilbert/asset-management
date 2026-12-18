package com.assethub.label.internal;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.assethub.asset.AssetApi;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.settings.SettingsApi;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Printing QR labels (FR-QR-02); every printed label is in the asset's history (SRS §10 criterion 6). */
@Service
public class LabelService {

	private final AssetApi assets;

	private final SettingsApi settings;

	private final AuditLog auditLog;

	LabelService(AssetApi assets, SettingsApi settings, AuditLog auditLog) {
		this.assets = assets;
		this.settings = settings;
		this.auditLog = auditLog;
	}

	/** One PDF with a 50 × 25 mm page per asset, in the order given. 404 lists tags that are unknown or out of scope. */
	@Transactional
	public byte[] print(List<String> tags, Function<String, String> qrUrl) {
		var found = assets.findVisible(tags);
		if (found.size() < tags.size()) {
			var missing = tags.stream().filter(t -> found.stream().noneMatch(a -> a.tag().equals(t))).toList();
			throw Problems.of(HttpStatus.NOT_FOUND, "NOT_FOUND", "Assets not found: " + String.join(", ", missing));
		}
		auditLog.recordAll(AuditAction.PRINT, "asset",
				found.stream().map(a -> new AuditLog.Change(String.valueOf(a.id()), null, Map.of("label", a.tag()))).toList());
		return LabelPdf.render(found.stream().map(a -> new LabelPdf.Label(qrUrl.apply(a.tag()), a.tag(), a.name())).toList(),
				settings.general().companyName());
	}

}
