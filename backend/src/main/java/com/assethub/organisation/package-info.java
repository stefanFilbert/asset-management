/**
 * Layer 1. Departments and employees; merge/rename; HR sync target (FR-DEP-01…07).
 * <p>
 * Read-only access to other modules' tables: {@code location} (department sites must be active sites).
 */
@ApplicationModule(displayName = "Organisation", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification" })
package com.assethub.organisation;

import org.springframework.modulith.ApplicationModule;
