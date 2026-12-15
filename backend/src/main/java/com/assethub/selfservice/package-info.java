/**
 * Layer 5. Read facade for employees: my assets, pending BAST, my requests (FR-ESS-01…04).
 */
@ApplicationModule(displayName = "Self-service", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment", "importing", "label", "stockopname" })
package com.assethub.selfservice;

import org.springframework.modulith.ApplicationModule;
