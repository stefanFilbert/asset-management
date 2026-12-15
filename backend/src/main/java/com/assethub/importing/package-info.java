/**
 * Layer 4. CSV/Excel import and go-live migration with dry run (FR-ADD-10, FR-CAT-10).
 */
@ApplicationModule(displayName = "Importing", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment" })
package com.assethub.importing;

import org.springframework.modulith.ApplicationModule;
