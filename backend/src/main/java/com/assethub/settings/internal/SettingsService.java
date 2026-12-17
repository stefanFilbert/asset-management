package com.assethub.settings.internal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Optional;

import javax.imageio.ImageIO;

import com.assethub.access.AccessApi;
import com.assethub.auditlog.AuditAction;
import com.assethub.auditlog.AuditLog;
import com.assethub.settings.GeneralSettings;
import com.assethub.settings.Logo;
import com.assethub.shared.web.Problems;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

	/** Small enough to keep in the database and to embed in every BAST PDF. */
	public static final int MAX_LOGO_BYTES = 512 * 1024;

	private final SettingsRepository repository;

	private final AccessApi access;

	private final AuditLog auditLog;

	SettingsService(SettingsRepository repository, AccessApi access, AuditLog auditLog) {
		this.repository = repository;
		this.access = access;
		this.auditLog = auditLog;
	}

	public GeneralSettings general() {
		return repository.general();
	}

	public Optional<Logo> logo() {
		return repository.logo();
	}

	@Transactional
	public GeneralSettings update(String companyName, String tagFormat, String language) {
		try {
			TagFormat.parse(tagFormat);
		}
		catch (IllegalArgumentException e) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_TAG_FORMAT", e.getMessage());
		}
		var before = repository.general();
		repository.update(companyName.strip(), tagFormat, language, OffsetDateTime.now(), access.currentUser().username());
		var after = repository.general();
		auditLog.record(AuditAction.UPDATE, "setting", "general", values(before), values(after));
		return after;
	}

	/** PNG or JPEG that decodes as an image; SVG is refused because it can carry scripts. */
	@Transactional
	public GeneralSettings setLogo(byte[] bytes) {
		var type = type(bytes);
		if (bytes.length > MAX_LOGO_BYTES) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "LOGO_TOO_LARGE", "The logo may be at most 512 KB.");
		}
		if (type == null || !decodes(bytes)) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "INVALID_LOGO", "Upload a PNG or JPEG image.");
		}
		repository.setLogo(new Logo(bytes, type), OffsetDateTime.now(), access.currentUser().username());
		auditLog.record(AuditAction.UPDATE, "setting", "logo", null, Map.of("type", type, "bytes", bytes.length));
		return repository.general();
	}

	@Transactional
	public GeneralSettings removeLogo() {
		repository.setLogo(null, OffsetDateTime.now(), access.currentUser().username());
		auditLog.record(AuditAction.DELETE, "setting", "logo", null, null);
		return repository.general();
	}

	private static Map<String, Object> values(GeneralSettings s) {
		return Map.of("companyName", s.companyName(), "tagFormat", s.tagFormat(), "defaultLanguage", s.defaultLanguage());
	}

	private static String type(byte[] b) {
		if (b.length > 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
			return "image/png";
		}
		if (b.length > 3 && (b[0] & 0xff) == 0xff && (b[1] & 0xff) == 0xd8 && (b[2] & 0xff) == 0xff) {
			return "image/jpeg";
		}
		return null;
	}

	private static boolean decodes(byte[] bytes) {
		try {
			return ImageIO.read(new ByteArrayInputStream(bytes)) != null;
		}
		catch (IOException e) {
			return false;
		}
	}

}
