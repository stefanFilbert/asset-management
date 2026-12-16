package com.assethub.importing.internal;

import java.util.List;

/** A batch with its errors (at most {@value ImportService#MAX_ERRORS}) and the tags of the assets it created. */
public record ImportResult(ImportBatchView batch, List<ImportRowError> errors, List<String> tags) {
}
