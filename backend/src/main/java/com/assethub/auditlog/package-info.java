/**
 * Layer 0. Append-only audit log of every change, with before/after values (FR-LOG-01/02).
 */
@ApplicationModule(displayName = "Audit log", allowedDependencies = { "shared" })
package com.assethub.auditlog;

import org.springframework.modulith.ApplicationModule;
