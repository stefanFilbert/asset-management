/**
 * Layer 2. Register, detail, add/edit, status state machine, search, export (FR-AST-01…09, FR-ADD-01…09, FR-ADD-11).
 */
@ApplicationModule(displayName = "Asset", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category" })
package com.assethub.asset;

import org.springframework.modulith.ApplicationModule;
