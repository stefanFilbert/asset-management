/**
 * Layer 4. QR codes and label PDFs (FR-QR-01…03).
 */
@ApplicationModule(displayName = "Label", allowedDependencies = { "shared", "access", "auditlog", "settings", "notification", "organisation", "location", "category", "asset", "depreciation", "handover", "assignment" })
package com.assethub.label;

import org.springframework.modulith.ApplicationModule;
