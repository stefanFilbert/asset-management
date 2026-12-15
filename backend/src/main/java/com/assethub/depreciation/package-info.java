/**
 * Layer 2. Monthly depreciation run, book value on a date, ERP journal (FR-DPR-01…04).
 */
@ApplicationModule(displayName = "Depreciation", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset" })
package com.assethub.depreciation;

import org.springframework.modulith.ApplicationModule;
