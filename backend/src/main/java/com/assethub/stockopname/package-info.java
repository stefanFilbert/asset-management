/**
 * Layer 4. Physical audits with idempotent offline scan intake (FR-AUD-01…09).
 * <p>
 * Read-only access to other modules' tables, for the expected snapshot and names in lists: {@code asset},
 * {@code employee}.
 */
@ApplicationModule(displayName = "Stock opname", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment" })
package com.assethub.stockopname;

import org.springframework.modulith.ApplicationModule;
