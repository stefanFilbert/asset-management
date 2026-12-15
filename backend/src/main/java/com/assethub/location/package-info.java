/**
 * Layer 1. Site › floor › room hierarchy (FR-LOC-01/02).
 */
@ApplicationModule(displayName = "Location", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification" })
package com.assethub.location;

import org.springframework.modulith.ApplicationModule;
