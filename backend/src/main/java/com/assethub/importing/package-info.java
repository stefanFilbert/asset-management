/**
 * Layer 4. CSV/Excel import and go-live migration with dry run (FR-ADD-10, FR-CAT-10). Assets are created through
 * {@code AssetApi}, row by row in savepoints of one transaction.
 * <p>
 * Read-only access to other modules' tables, for names in lists: {@code category}.
 */
@ApplicationModule(displayName = "Importing", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment" })
package com.assethub.importing;

import org.springframework.modulith.ApplicationModule;
