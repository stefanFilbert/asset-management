package com.assethub.settings;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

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
		return formatTags(prefix, seq, 1).getFirst();
	}

	/** {@code count} consecutive tags from {@code firstSeq}, reading the format once (imports). */
	public List<String> formatTags(String prefix, long firstSeq, int count) {
		var format = TagFormat.parse(service.general().tagFormat());
		var today = LocalDate.now(AppTime.ZONE);
		return LongStream.range(firstSeq, firstSeq + count).mapToObj(seq -> format.render(prefix, seq, today)).toList();
	}

}
