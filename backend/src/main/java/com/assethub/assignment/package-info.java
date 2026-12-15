/**
 * Layer 3. Check-out, check-in, loans, reminders, pool car booking (FR-CHK-01/02, 06…10).
 */
@ApplicationModule(displayName = "Assignment", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "handover" })
package com.assethub.assignment;

import org.springframework.modulith.ApplicationModule;
