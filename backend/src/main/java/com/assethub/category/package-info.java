/**
 * Layer 1. Category tree, tag prefixes, defaults, custom-field definitions and validator (FR-CAT-01…09).
 */
@ApplicationModule(displayName = "Category", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification" })
package com.assethub.category;

import org.springframework.modulith.ApplicationModule;
