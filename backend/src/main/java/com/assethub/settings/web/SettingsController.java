package com.assethub.settings.web;

import java.io.IOException;
import java.time.Duration;

import com.assethub.settings.GeneralSettings;
import com.assethub.settings.internal.SettingsService;
import com.assethub.shared.web.Problems;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** General settings (FR-SET-03). Every signed-in user may read them: the app needs the name, logo and language. */
@Tag(name = "settings")
@RestController
@RequestMapping("/api/v1/settings")
class SettingsController {

	private final SettingsService service;

	SettingsController(SettingsService service) {
		this.service = service;
	}

	record SettingsRequest(@NotBlank @Size(max = 120) String companyName, @NotBlank @Size(max = 40) String tagFormat,
			@NotBlank @Pattern(regexp = "id|en") String defaultLanguage) {
	}

	@GetMapping
	GeneralSettings getSettings() {
		return service.general();
	}

	@PutMapping
	@PreAuthorize("@access.can('SETTINGS_MANAGE')")
	GeneralSettings updateSettings(@RequestBody @Valid SettingsRequest body) {
		return service.update(body.companyName(), body.tagFormat(), body.defaultLanguage());
	}

	@GetMapping("/logo")
	ResponseEntity<byte[]> getLogo() {
		var logo = service.logo().orElseThrow(() -> Problems.notFound("Logo", "general"));
		return ResponseEntity.ok()
			.contentType(MediaType.parseMediaType(logo.type()))
			.cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
			.body(logo.bytes());
	}

	/** PNG or JPEG, at most 512 KB. */
	@PutMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("@access.can('SETTINGS_MANAGE')")
	GeneralSettings uploadLogo(@RequestPart MultipartFile file) throws IOException {
		if (file.getSize() > SettingsService.MAX_LOGO_BYTES) {
			throw Problems.of(HttpStatus.BAD_REQUEST, "LOGO_TOO_LARGE", "The logo may be at most 512 KB.");
		}
		return service.setLogo(file.getBytes());
	}

	@DeleteMapping("/logo")
	@PreAuthorize("@access.can('SETTINGS_MANAGE')")
	GeneralSettings deleteLogo() {
		return service.removeLogo();
	}

}
