/**
 * Layer 2. Register, detail, add/edit, status state machine, search, export (FR-AST-01…09, FR-ADD-01…09, FR-ADD-11).
 * <p>
 * Read-only access to other modules' tables, for names in lists and search: {@code category}, {@code location},
 * {@code department}, {@code employee}, and {@code depreciation_entry} for the book value.
 */
@ApplicationModule(displayName = "Asset", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category" })
package com.assethub.asset;

import org.springframework.modulith.ApplicationModule;
