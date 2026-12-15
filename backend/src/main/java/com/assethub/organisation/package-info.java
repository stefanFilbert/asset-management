/**
 * Layer 1. Departments and employees; merge/rename; HR sync target (FR-DEP-01…07).
 */
@ApplicationModule(displayName = "Organisation", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification" })
package com.assethub.organisation;

import org.springframework.modulith.ApplicationModule;
