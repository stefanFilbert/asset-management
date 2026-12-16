/**
 * Layer 3. Check-out, check-in, loans, reminders, pool car booking (FR-CHK-01/02, 06…10). Asset status and holder
 * change through {@code AssetApi}, BASTs through {@code HandoverApi}, both in the same transaction.
 * <p>
 * Read-only access to other modules' tables, for names in lists: {@code asset}, {@code employee}, {@code location},
 * {@code handover_document}.
 */
@ApplicationModule(displayName = "Assignment", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "handover" })
package com.assethub.assignment;

import org.springframework.modulith.ApplicationModule;
