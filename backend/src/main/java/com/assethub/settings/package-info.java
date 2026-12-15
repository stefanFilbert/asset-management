/**
 * Layer 0. General settings and encrypted integration configuration (FR-SET-02/03).
 */
@ApplicationModule(displayName = "Settings", allowedDependencies = { "shared", "access", "auditlog" })
package com.assethub.settings;

import org.springframework.modulith.ApplicationModule;
