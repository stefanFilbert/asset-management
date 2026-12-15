/**
 * Shared kernel: technical code with no business rules. Open module, so every
 * sub-package (web, idempotency, numbering, storage, pdf, spreadsheet, crypto,
 * time, jobs) may be used by all business modules.
 */
@ApplicationModule(displayName = "Shared kernel", type = ApplicationModule.Type.OPEN)
package com.assethub.shared;

import org.springframework.modulith.ApplicationModule;
