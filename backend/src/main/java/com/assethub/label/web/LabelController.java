package com.assethub.label.web;

import java.util.List;

import com.assethub.asset.AssetApi;
import com.assethub.label.internal.LabelPdf;
import com.assethub.label.internal.QrCodes;
import com.assethub.settings.SettingsApi;
import com.assethub.shared.web.Problems;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** QR labels (FR-QR-01…03). The QR holds {@code <public URL>/a/<tag>}, which opens the asset in the app. */
@Tag(name = "labels")
@RestController
@RequestMapping("/api/v1/labels")
class LabelController {

	private final AssetApi assets;

	private final String publicUrl;

	private final SettingsApi settings;

	LabelController(AssetApi assets, @Value("${assethub.public-url}") String publicUrl, SettingsApi settings) {
		this.assets = assets;
		this.publicUrl = publicUrl.replaceAll("/+$", "");
		this.settings = settings;
	}

	/** One PDF with a 50 × 25 mm page per asset, in the order given. 404 lists tags that are unknown or out of scope. */
	@PostMapping(produces = MediaType.APPLICATION_PDF_VALUE)
	@PreAuthorize("@access.can('LABEL_PRINT')")
	byte[] printLabels(@RequestBody @Valid LabelRequest body) {
		var tags = body.tags().stream().map(String::strip).distinct().toList();
		var found = assets.findVisible(tags);
		if (found.size() < tags.size()) {
			var missing = tags.stream().filter(t -> found.stream().noneMatch(a -> a.tag().equals(t))).toList();
			throw Problems.of(HttpStatus.NOT_FOUND, "NOT_FOUND", "Assets not found: " + String.join(", ", missing));
		}
		return LabelPdf.render(found.stream().map(a -> new LabelPdf.Label(url(a.tag()), a.tag(), a.name())).toList(),
				settings.general().companyName());
	}

	/** The asset's QR code as SVG, for the detail page (FR-AST-06). */
	@GetMapping(value = "/{tag}/qr", produces = "image/svg+xml")
	@PreAuthorize("@access.can('ASSET_VIEW')")
	String getQrCode(@PathVariable String tag) {
		if (assets.findVisible(List.of(tag)).isEmpty()) {
			throw Problems.notFound("Asset", tag);
		}
		return QrCodes.svg(url(tag));
	}

	private String url(String tag) {
		return publicUrl + "/a/" + tag;
	}

	record LabelRequest(@NotEmpty @Size(max = 500) List<@NotBlank String> tags) {
	}

}
