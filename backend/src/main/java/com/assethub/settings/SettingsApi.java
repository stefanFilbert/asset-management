package com.assethub.settings;

import java.time.LocalDate;
import java.util.Optional;

import com.assethub.settings.internal.SettingsService;
import com.assethub.settings.internal.TagFormat;
import com.assethub.shared.pdf.Letterhead;
import com.assethub.shared.time.AppTime;
import org.springframework.stereotype.Component;

/** Entry point for other modules: company name and logo for documents, and the asset tag format. */
@Component
public class SettingsApi {

	private final SettingsService service;

	SettingsApi(SettingsService service) {
		this.service = service;
	}

	public GeneralSettings general() {
		return service.general();
	}

	public Optional<Logo> logo() {
		return service.logo();
	}

	/** Company name and logo for the top of generated documents. */
	public Letterhead letterhead() {
		return new Letterhead(service.general().companyName(), service.logo().map(Logo::bytes).orElse(null));
	}

	/** The tag for a category prefix and sequence number in the configured format, for example {@code AST-LPT-00042}. */
	public String formatTag(String prefix, long seq) {
		return TagFormat.parse(service.general().tagFormat()).render(prefix, seq, LocalDate.now(AppTime.ZONE));
	}

}
