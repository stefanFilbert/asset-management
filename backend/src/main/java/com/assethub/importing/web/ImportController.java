package com.assethub.importing.web;

import java.io.IOException;

import com.assethub.importing.internal.ImportBatchView;
import com.assethub.importing.internal.ImportMode;
import com.assethub.importing.internal.ImportResult;
import com.assethub.importing.internal.ImportService;
import com.assethub.shared.web.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Asset import and go-live migration (FR-ADD-10). Users see and run imports only for the asset groups in their scope. */
@Tag(name = "imports")
@RestController
@RequestMapping("/api/v1/imports")
class ImportController {

	private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

	private final ImportService service;

	ImportController(ImportService service) {
		this.service = service;
	}

	/** The .xlsx template for a category and its sub-categories, with help and the codes rows may use. */
	@GetMapping(value = "/template", produces = XLSX)
	@PreAuthorize("@access.can('ASSET_IMPORT')")
	ResponseEntity<byte[]> downloadImportTemplate(@RequestParam long categoryId) {
		var template = service.template(categoryId);
		return ResponseEntity.ok()
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(template.getKey()).build().toString())
			.body(template.getValue());
	}

	/**
	 * Checks and imports a .xlsx, .xls or .csv file of at most 5,000 rows, with errors per row and column. A dry run
	 * changes nothing. ALL_OR_NOTHING imports only when every row is valid; VALID_ROWS imports the valid ones.
	 */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("@access.can('ASSET_IMPORT')")
	ImportResult importAssets(@RequestParam long categoryId, @RequestParam(defaultValue = "ALL_OR_NOTHING") ImportMode mode,
			@RequestParam(defaultValue = "false") boolean dryRun, @RequestPart MultipartFile file) throws IOException {
		return service.run(categoryId, mode, dryRun, file.getOriginalFilename(), file.getBytes());
	}

	/** Imports and dry runs, newest first. */
	@GetMapping
	@PreAuthorize("@access.can('ASSET_IMPORT')")
	PageResponse<ImportBatchView> listImports(@RequestParam(defaultValue = "0") @Min(0) int page,
			@RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
		return service.list(page, size);
	}

	/** One import with its errors and the tags it created, for printing labels (FR-QR-03). */
	@GetMapping("/{id}")
	@PreAuthorize("@access.can('ASSET_IMPORT')")
	ImportResult getImport(@PathVariable long id) {
		return service.get(id);
	}

}
