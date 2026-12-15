/**
 * Layer 4. Physical audits with idempotent offline scan intake (FR-AUD-01…09).
 */
@ApplicationModule(displayName = "Stock opname", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment" })
package com.assethub.stockopname;

import org.springframework.modulith.ApplicationModule;
